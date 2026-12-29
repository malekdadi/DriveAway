package com.driveaway.reservation.service;

import com.driveaway.reservation.client.VehiculeClient;
import com.driveaway.reservation.client.VehiculeDto;
import com.driveaway.reservation.config.OptionsProperties;
import com.driveaway.reservation.dto.options.*;
import com.driveaway.reservation.exception.BadRequestException;
import com.driveaway.reservation.exception.ConflictException;
import com.driveaway.reservation.exception.ResourceNotFoundException;
import com.driveaway.reservation.model.*;
import com.driveaway.reservation.repository.ContratRepository;
import com.driveaway.reservation.repository.OptionLocationRepository;
import com.driveaway.reservation.repository.ReservationOptionRepository;
import com.driveaway.reservation.repository.ReservationRepository;
import com.driveaway.reservation.repository.StockOptionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Period;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * Options et équipements d'une réservation.
 * <ul>
 *   <li>prix = prix journalier × jours × quantité, avec un plafond par unité pour les longues locations ;</li>
 *   <li>stock par agence (agence de retrait) pour les équipements physiques, vérifié jour par jour sur la période ;</li>
 *   <li>règles : conducteur supplémentaire d'au moins 21 ans, assurance tous risques obligatoire pour un SUV.</li>
 * </ul>
 * READ_COMMITTED : après le verrou de la ligne de stock, le comptage des options déjà réservées doit voir
 * celles validées par une requête concurrente (en REPEATABLE READ, MySQL relirait une photo plus ancienne).
 */
@Service
@Transactional(isolation = Isolation.READ_COMMITTED)
public class OptionService {

    private static final Logger log = LoggerFactory.getLogger(OptionService.class);

    /** Réservations qui occupent le stock (comme pour les véhicules). */
    static final Set<StatutReservation> STATUTS_BLOQUANTS =
            EnumSet.of(StatutReservation.EN_ATTENTE, StatutReservation.CONFIRMEE);

    private final OptionLocationRepository optionRepository;
    private final StockOptionRepository stockRepository;
    private final ReservationOptionRepository ligneRepository;
    private final ReservationRepository reservationRepository;
    private final ContratRepository contratRepository;
    private final VehiculeClient vehiculeClient;
    private final OptionsProperties props;

    public OptionService(OptionLocationRepository optionRepository,
                         StockOptionRepository stockRepository,
                         ReservationOptionRepository ligneRepository,
                         ReservationRepository reservationRepository,
                         ContratRepository contratRepository,
                         VehiculeClient vehiculeClient,
                         OptionsProperties props) {
        this.optionRepository = optionRepository;
        this.stockRepository = stockRepository;
        this.ligneRepository = ligneRepository;
        this.reservationRepository = reservationRepository;
        this.contratRepository = contratRepository;
        this.vehiculeClient = vehiculeClient;
        this.props = props;
    }

    // ================= Catalogue et stock (agence / admin) =================

    @Transactional(readOnly = true)
    public List<OptionCatalogueResponse> catalogue() {
        return optionRepository.findAllByOrderByCodeAsc().stream().map(OptionCatalogueResponse::from).toList();
    }

    /** Crée l'option si le code est nouveau, sinon la modifie (les réservations existantes gardent leur prix). */
    public OptionCatalogueResponse enregistrerOption(String code, OptionCatalogueRequest req) {
        String codeNormalise = normaliser(code);
        if (!codeNormalise.matches("[A-Z0-9_]{2,40}")) {
            throw new BadRequestException("Code de l'option invalide : 2 à 40 lettres sans accent, chiffres ou _");
        }
        OptionLocation o = optionRepository.findByCode(codeNormalise).orElseGet(OptionLocation::new);
        o.setCode(codeNormalise);
        o.setLibelle(req.libelle());
        o.setPrixJournalier(req.prixJournalier());
        o.setPlafond(req.plafond());
        o.setQuantiteMax(req.quantiteMax());
        o.setStockLimite(req.stockLimite());
        o.setConducteurRequis(req.conducteurRequis());
        o.setActif(req.actif() == null || req.actif());
        return OptionCatalogueResponse.from(optionRepository.save(o));
    }

    public StockResponse definirStock(Long agenceId, String code, int quantite) {
        OptionLocation o = option(code);
        if (!o.isStockLimite()) {
            throw new ConflictException("L'option " + o.getCode() + " n'a pas de stock (elle est toujours disponible)");
        }
        StockOption s = stockRepository.findByOptionIdOptionAndAgenceId(o.getIdOption(), agenceId)
                .orElseGet(() -> {
                    StockOption nouveau = new StockOption();
                    nouveau.setOption(o);
                    nouveau.setAgenceId(agenceId);
                    return nouveau;
                });
        s.setQuantite(quantite);
        stockRepository.save(s);
        return new StockResponse(agenceId, o.getCode(), quantite);
    }

    /** Ce qui reste réservable dans une agence sur une période, option par option. */
    @Transactional(readOnly = true)
    public List<DisponibiliteOptionResponse> disponibilite(Long agenceId, LocalDate debut, LocalDate fin) {
        verifierPeriode(debut, fin);
        return optionRepository.findAllByOrderByCodeAsc().stream()
                .filter(OptionLocation::isActif)
                .map(o -> {
                    if (!o.isStockLimite()) {
                        return new DisponibiliteOptionResponse(o.getCode(), o.getLibelle(), false, null, null, null);
                    }
                    int stock = stockRepository.findByOptionIdOptionAndAgenceId(o.getIdOption(), agenceId)
                            .map(StockOption::getQuantite).orElse(0);
                    int pic = picUtilisation(occupations(o, agenceId, debut, fin, null), debut, fin);
                    return new DisponibiliteOptionResponse(o.getCode(), o.getLibelle(), true,
                            stock, pic, Math.max(0, stock - pic));
                })
                .toList();
    }

    // ================= Options d'une réservation (client) =================

    @Transactional(readOnly = true)
    public OptionsReservationResponse consulter(Long reservationId) {
        Reservation r = reservation(reservationId);
        return reponse(r, lignes(reservationId));
    }

    /**
     * Remplace toutes les options de la réservation par celles demandées, après avoir vérifié
     * les quantités, l'âge des conducteurs, l'assurance obligatoire et le stock de l'agence.
     */
    public OptionsReservationResponse choisir(Long reservationId, OptionsReservationRequest req) {
        Reservation r = reservation(reservationId);
        if (r.getStatut() != StatutReservation.EN_ATTENTE && r.getStatut() != StatutReservation.CONFIRMEE) {
            throw new ConflictException("Les options d'une réservation " + r.getStatut() + " ne peuvent plus être modifiées");
        }
        Optional<Contrat> contrat = contratRepository.findByReservationIdReservation(reservationId);
        if (contrat.map(Contrat::estSigne).orElse(false)) {
            throw new ConflictException("Le contrat de cette réservation est signé : les options ne peuvent plus être modifiées");
        }

        // 1. Lecture et contrôle de chaque option demandée
        Map<String, OptionChoixRequest> parCode = new LinkedHashMap<>();
        for (OptionChoixRequest choix : req.options()) {
            if (parCode.put(normaliser(choix.code()), choix) != null) {
                throw new BadRequestException("L'option " + normaliser(choix.code())
                        + " est en double : indiquez-la une seule fois avec la quantité voulue");
            }
        }
        List<ReservationOption> nouvelles = new ArrayList<>();
        for (Map.Entry<String, OptionChoixRequest> e : parCode.entrySet()) {
            OptionLocation o = option(e.getKey());
            if (!o.isActif()) {
                throw new ConflictException("L'option " + o.getCode() + " n'est plus proposée");
            }
            nouvelles.add(construireLigne(r, o, e.getValue()));
        }

        // 2. Assurance obligatoire selon la catégorie du véhicule
        Set<String> codes = parCode.keySet();
        verifierAssuranceObligatoire(r, codes);

        // 3. Remplacement des anciennes lignes, puis contrôle du stock (la réservation elle-même est exclue)
        BigDecimal ancienTotal = montantOptions(r);
        ligneRepository.deleteByReservationIdReservation(reservationId);
        ligneRepository.flush();
        for (ReservationOption ligne : nouvelles) {
            verifierStock(ligne.getOption(), r, ligne.getQuantite());
        }
        ligneRepository.saveAll(nouvelles);

        // 4. Nouveau montant : on retire l'ancien total des options et on ajoute le nouveau
        BigDecimal nouveauTotal = total(nouvelles);
        r.setMontantOptions(nouveauTotal);
        r.setMontantEstime(r.getMontantEstime().subtract(ancienTotal).add(nouveauTotal));
        reservationRepository.save(r);
        contrat.ifPresent(c -> {   // contrat pas encore signé : il suit
            c.setMontantTotal(r.getMontantEstime());
            c.annulerCodeSignature();
        });

        log.info("Réservation {} : {} option(s), total options {}", reservationId, nouvelles.size(), nouveauTotal);
        return reponse(r, nouvelles);
    }

    // ================= Appels depuis ReservationService =================

    /**
     * Après un changement de dates ou d'agence (modification, prolongation) : recalcule le prix des options
     * (prix d'origine conservé), revérifie le stock et l'âge des conducteurs. Renvoie le nouveau total.
     */
    public BigDecimal recalculer(Reservation r) {
        if (r.getIdReservation() == null) {
            return BigDecimal.ZERO.setScale(2);
        }
        List<ReservationOption> lignes = lignes(r.getIdReservation());
        long jours = nombreJours(r.getDateDebut(), r.getDateFin());
        for (ReservationOption ligne : lignes) {
            for (ConducteurSupplementaire c : ligne.getConducteurs()) {
                verifierAge(c.getNomComplet(), c.getDateNaissance(), r.getDateDebut());
            }
            if (ligne.getOption().isStockLimite()) {
                verifierStock(ligne.getOption(), r, ligne.getQuantite());
            }
            ligne.setMontant(montantLigne(ligne.getPrixJournalier(), ligne.getPlafond(), jours, ligne.getQuantite()));
        }
        BigDecimal totalOptions = total(lignes);
        r.setMontantOptions(totalOptions);
        return totalOptions;
    }

    /** Avant la confirmation : l'assurance doit être prise si la catégorie du véhicule l'impose. */
    @Transactional(readOnly = true)
    public void verifierAvantConfirmation(Reservation r) {
        Set<String> codes = new HashSet<>();
        lignes(r.getIdReservation()).forEach(l -> codes.add(l.getOption().getCode()));
        verifierAssuranceObligatoire(r, codes);
    }

    /** Avant la suppression d'une réservation. */
    public void supprimerPour(Long reservationId) {
        ligneRepository.deleteByReservationIdReservation(reservationId);
    }

    // ================= Règles =================

    private ReservationOption construireLigne(Reservation r, OptionLocation o, OptionChoixRequest choix) {
        List<ConducteurRequest> conducteurs = choix.conducteurs() == null ? List.of() : choix.conducteurs();
        int quantite;
        if (o.isConducteurRequis()) {
            if (conducteurs.isEmpty()) {
                throw new BadRequestException("L'option " + o.getCode()
                        + " demande la liste des conducteurs (nom complet et date de naissance)");
            }
            quantite = conducteurs.size();
            if (choix.quantite() != null && choix.quantite() != quantite) {
                throw new BadRequestException("Quantité " + choix.quantite() + " différente du nombre de conducteurs ("
                        + quantite + ")");
            }
            for (ConducteurRequest c : conducteurs) {
                verifierAge(c.nomComplet(), c.dateNaissance(), r.getDateDebut());
            }
        } else {
            if (!conducteurs.isEmpty()) {
                throw new BadRequestException("L'option " + o.getCode() + " ne prend pas de conducteurs");
            }
            quantite = choix.quantite() == null ? 1 : choix.quantite();
        }
        if (quantite < 1) {
            throw new BadRequestException("La quantité de " + o.getCode() + " doit être au moins 1");
        }
        if (quantite > o.getQuantiteMax()) {
            throw new BadRequestException("Au plus " + o.getQuantiteMax() + " × " + o.getLibelle()
                    + " par réservation (demandé : " + quantite + ")");
        }

        ReservationOption ligne = new ReservationOption();
        ligne.setReservation(r);
        ligne.setOption(o);
        ligne.setQuantite(quantite);
        ligne.setPrixJournalier(o.getPrixJournalier());
        ligne.setPlafond(o.getPlafond());
        ligne.setMontant(montantLigne(o.getPrixJournalier(), o.getPlafond(),
                nombreJours(r.getDateDebut(), r.getDateFin()), quantite));
        conducteurs.forEach(c -> ligne.getConducteurs()
                .add(new ConducteurSupplementaire(c.nomComplet().trim(), c.dateNaissance(), c.numeroPermis())));
        return ligne;
    }

    private void verifierAge(String nom, LocalDate dateNaissance, LocalDate dateDebut) {
        if (age(dateNaissance, dateDebut) > 100) {
            throw new BadRequestException("Date de naissance de " + nom + " invalide : vérifiez l'année");
        }
        if (age(dateNaissance, dateDebut) < props.ageMinimumConducteur()) {
            throw new BadRequestException("Le conducteur supplémentaire " + nom + " doit avoir au moins "
                    + props.ageMinimumConducteur() + " ans le " + dateDebut + " (début de la location)");
        }
    }

    /**
     * Assurance obligatoire pour certaines catégories (SUV). La règle porte sur la catégorie <b>réservée</b> :
     * après un surclassement Berline → SUV (offert par l'agence) elle ne s'applique pas, mais un SUV remplacé
     * par un autre SUV la garde. Ignorée si vehicule-service ne répond pas.
     */
    private void verifierAssuranceObligatoire(Reservation r, Set<String> codesChoisis) {
        if (codesChoisis.contains(props.assuranceObligatoire())) {
            return;
        }
        Long vehiculeReserve = r.getVehiculeIdInitial() != null ? r.getVehiculeIdInitial() : r.getVehiculeId();
        String categorie = categorieVehicule(vehiculeReserve);
        if (props.assuranceObligatoirePour(categorie)) {
            throw new ConflictException("L'option " + props.assuranceObligatoire()
                    + " est obligatoire pour un véhicule de catégorie " + categorie
                    + " : ajoutez-la avec PUT /api/reservations/" + r.getIdReservation() + "/options");
        }
    }

    private String categorieVehicule(Long vehiculeId) {
        VehiculeDto v = vehiculeClient.getVehicule(vehiculeId);   // null = vehicule-service indisponible
        if (v == null) {
            log.warn("Catégorie du véhicule {} inconnue (vehicule-service indisponible) : règle d'assurance ignorée",
                    vehiculeId);
            return null;
        }
        return v.nomCategorie();
    }

    /** Le stock de l'agence de retrait doit suffire chaque jour de la période. La ligne de stock est verrouillée. */
    private void verifierStock(OptionLocation o, Reservation r, int quantite) {
        if (!o.isStockLimite()) {
            return;
        }
        int stock = stockRepository.verrouiller(o.getIdOption(), r.getAgenceRetraitId())
                .map(StockOption::getQuantite).orElse(0);
        int pic = picUtilisation(occupations(o, r.getAgenceRetraitId(), r.getDateDebut(), r.getDateFin(),
                r.getIdReservation()), r.getDateDebut(), r.getDateFin());
        if (pic + quantite > stock) {
            throw new ConflictException("Plus assez de « " + o.getLibelle() + " » à l'agence " + r.getAgenceRetraitId()
                    + " du " + r.getDateDebut() + " au " + r.getDateFin() + " : stock " + stock
                    + ", déjà réservés " + pic + " (jour le plus chargé), demandé " + quantite);
        }
    }

    private List<Occupation> occupations(OptionLocation o, Long agenceId, LocalDate debut, LocalDate fin, Long excludeId) {
        return ligneRepository.occupations(o.getIdOption(), agenceId, debut, fin, STATUTS_BLOQUANTS, excludeId)
                .stream()
                .map(l -> new Occupation(l.getReservation().getDateDebut(), l.getReservation().getDateFin(), l.getQuantite()))
                .toList();
    }

    // ================= Calculs purs (testés sans Spring) =================

    /** Une réservation qui utilise {@code quantite} exemplaires du {@code debut} au {@code fin} inclus. */
    record Occupation(LocalDate debut, LocalDate fin, int quantite) {
    }

    /**
     * Nombre maximal d'exemplaires utilisés le même jour entre {@code debut} et {@code fin} (inclus).
     * On ne fait pas la simple somme : deux réservations qui ne se touchent pas peuvent partager le même siège.
     * Balayage : +quantité le premier jour, −quantité le lendemain du dernier jour, et on garde le maximum.
     */
    static int picUtilisation(List<Occupation> occupations, LocalDate debut, LocalDate fin) {
        TreeMap<LocalDate, Integer> variations = new TreeMap<>();
        for (Occupation o : occupations) {
            LocalDate d = o.debut().isBefore(debut) ? debut : o.debut();
            LocalDate f = o.fin().isAfter(fin) ? fin : o.fin();
            if (f.isBefore(d)) {
                continue;   // ne touche pas la période
            }
            variations.merge(d, o.quantite(), Integer::sum);
            variations.merge(f.plusDays(1), -o.quantite(), Integer::sum);
        }
        int courant = 0;
        int max = 0;
        for (int variation : variations.values()) {
            courant += variation;
            max = Math.max(max, courant);
        }
        return max;
    }

    /** Prix d'une ligne : (prix journalier × jours, limité au plafond) × quantité. */
    static BigDecimal montantLigne(BigDecimal prixJournalier, BigDecimal plafond, long jours, int quantite) {
        BigDecimal unite = prixJournalier.multiply(BigDecimal.valueOf(jours));
        if (plafond != null && unite.compareTo(plafond) > 0) {
            unite = plafond;
        }
        return unite.multiply(BigDecimal.valueOf(quantite)).setScale(2, RoundingMode.HALF_UP);
    }

    static int age(LocalDate dateNaissance, LocalDate aLaDate) {
        return Period.between(dateNaissance, aLaDate).getYears();
    }

    /** Même règle que la location : les deux bornes comptent. */
    static long nombreJours(LocalDate debut, LocalDate fin) {
        return ChronoUnit.DAYS.between(debut, fin) + 1;
    }

    // ================= Utilitaires =================

    private OptionsReservationResponse reponse(Reservation r, List<ReservationOption> lignes) {
        long jours = nombreJours(r.getDateDebut(), r.getDateFin());
        List<LigneOptionResponse> details = lignes.stream().map(l -> new LigneOptionResponse(
                l.getOption().getCode(), l.getOption().getLibelle(), l.getQuantite(),
                l.getPrixJournalier(), l.getPlafond(),
                l.getPlafond() != null && l.getPrixJournalier().multiply(BigDecimal.valueOf(jours)).compareTo(l.getPlafond()) > 0,
                l.getMontant(), List.copyOf(l.getConducteurs()))).toList();
        return new OptionsReservationResponse(r.getIdReservation(), jours, details, total(lignes), r.getMontantEstime());
    }

    private static BigDecimal total(List<ReservationOption> lignes) {
        return lignes.stream().map(ReservationOption::getMontant)
                .reduce(BigDecimal.ZERO, BigDecimal::add).setScale(2, RoundingMode.HALF_UP);
    }

    private static BigDecimal montantOptions(Reservation r) {
        return r.getMontantOptions() != null ? r.getMontantOptions() : BigDecimal.ZERO;
    }

    private static void verifierPeriode(LocalDate debut, LocalDate fin) {
        if (fin.isBefore(debut)) {
            throw new BadRequestException("dateFin doit être supérieure ou égale à dateDebut");
        }
    }

    private List<ReservationOption> lignes(Long reservationId) {
        return ligneRepository.findByReservationIdReservationOrderByIdReservationOptionAsc(reservationId);
    }

    private Reservation reservation(Long id) {
        return reservationRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Réservation introuvable : " + id));
    }

    private OptionLocation option(String code) {
        String c = normaliser(code);
        return optionRepository.findByCode(c)
                .orElseThrow(() -> new ResourceNotFoundException("Option inconnue : " + c));
    }

    private static String normaliser(String code) {
        return code == null ? null : code.trim().toUpperCase(Locale.ROOT);
    }
}
