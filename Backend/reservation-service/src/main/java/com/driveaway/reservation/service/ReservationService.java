package com.driveaway.reservation.service;

import com.driveaway.reservation.client.AgenceClient;
import com.driveaway.reservation.client.UserClient;
import com.driveaway.reservation.client.VehiculeClient;
import com.driveaway.reservation.client.VehiculeDto;
import com.driveaway.reservation.dto.ProlongationRequest;
import com.driveaway.reservation.dto.ReservationConflitResponse;
import com.driveaway.reservation.dto.ReservationRequest;
import com.driveaway.reservation.dto.ReservationResponse;
import com.driveaway.reservation.exception.BadRequestException;
import com.driveaway.reservation.exception.ConflictException;
import com.driveaway.reservation.exception.ResourceNotFoundException;
import com.driveaway.reservation.messaging.ReservationProducer;
import com.driveaway.reservation.model.Contrat;
import com.driveaway.reservation.model.MotifAnnulation;
import com.driveaway.reservation.model.Reservation;
import com.driveaway.reservation.model.StatutContrat;
import com.driveaway.reservation.model.StatutReservation;
import com.driveaway.reservation.repository.ContratRepository;
import com.driveaway.reservation.repository.DemandeAttenteRepository;
import com.driveaway.reservation.repository.ReservationRepository;
import com.driveaway.reservation.repository.VerrouVehiculeRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * READ_COMMITTED : après le verrou du véhicule, les contrôles de disponibilité doivent voir les réservations
 * validées par une requête concurrente (en REPEATABLE READ, MySQL relirait une photo prise avant le verrou).
 */
@Service
@Transactional(isolation = Isolation.READ_COMMITTED)
public class ReservationService {

    private static final Logger log = LoggerFactory.getLogger(ReservationService.class);

    /** Durée au-delà de laquelle une réservation EN_ATTENTE non confirmée expire. */
    static final Duration DELAI_EXPIRATION_EN_ATTENTE = Duration.ofHours(24);

    /** Statuts qui bloquent le véhicule sur la période. */
    private static final Set<StatutReservation> STATUTS_BLOQUANTS =
            EnumSet.of(StatutReservation.EN_ATTENTE, StatutReservation.CONFIRMEE);

    private final ReservationRepository reservationRepository;
    private final ContratRepository contratRepository;
    private final VehiculeClient vehiculeClient;
    private final UserClient userClient;
    private final AgenceClient agenceClient;
    private final ReservationProducer reservationProducer;
    private final FlotteService flotteService;
    private final SignatureService signatureService;
    private final DemandeAttenteRepository demandeAttenteRepository;
    private final ApplicationEventPublisher evenementsInternes;
    private final OptionService optionService;
    private final VerrouVehiculeRepository verrouVehiculeRepository;
    private final TarifService tarifService;

    public ReservationService(ReservationRepository reservationRepository,
                              ContratRepository contratRepository,
                              VehiculeClient vehiculeClient,
                              UserClient userClient,
                              AgenceClient agenceClient,
                              ReservationProducer reservationProducer,
                              FlotteService flotteService,
                              SignatureService signatureService,
                              DemandeAttenteRepository demandeAttenteRepository,
                              ApplicationEventPublisher evenementsInternes,
                              OptionService optionService,
                              VerrouVehiculeRepository verrouVehiculeRepository,
                              TarifService tarifService) {
        this.reservationRepository = reservationRepository;
        this.contratRepository = contratRepository;
        this.vehiculeClient = vehiculeClient;
        this.userClient = userClient;
        this.agenceClient = agenceClient;
        this.reservationProducer = reservationProducer;
        this.flotteService = flotteService;
        this.signatureService = signatureService;
        this.demandeAttenteRepository = demandeAttenteRepository;
        this.evenementsInternes = evenementsInternes;
        this.optionService = optionService;
        this.verrouVehiculeRepository = verrouVehiculeRepository;
        this.tarifService = tarifService;
    }

    // ---------- CREATE ----------
    /** Demande d'un client : le prix par jour est le tarif officiel, quel que soit le prix envoyé. */
    @Transactional(isolation = Isolation.READ_COMMITTED)   // relit les réservations validées pendant l'attente du verrou
    public ReservationResponse creer(ReservationRequest req) {
        return enregistrer(req, false);
    }

    /** Offre de la liste d'attente ou proposition de l'agence : le prix déjà annoncé au client est respecté. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ReservationResponse creerAuPrixConvenu(ReservationRequest req) {
        return enregistrer(req, true);
    }

    private ReservationResponse enregistrer(ReservationRequest req, boolean prixConvenu) {
        verifierDates(req.dateDebut(), req.dateFin());
        verifierDebutPasPasse(req.dateDebut());
        verifierReferencesExternes(req);          // appels distants avant le verrou : il est gardé moins longtemps
        BigDecimal prixJournalier = prixConvenu ? req.prixJournalier()
                : tarifService.prixJournalier(req.vehiculeId(), req.prixJournalier());
        verifierDisponibilite(req.vehiculeId(), req.dateDebut(), req.dateFin(), null);

        Reservation r = new Reservation();
        r.setClientId(req.clientId());
        r.setVehiculeId(req.vehiculeId());
        r.setAgenceRetraitId(req.agenceRetraitId());
        r.setAgenceRetourId(req.agenceRetourId() != null ? req.agenceRetourId() : req.agenceRetraitId());
        r.setPointRetraitId(req.pointRetraitId());
        r.setPointRetourId(req.pointRetourId() != null ? req.pointRetourId() : req.pointRetraitId());
        r.setDateDebut(req.dateDebut());
        r.setDateFin(req.dateFin());
        r.setPrixJournalier(prixJournalier);
        appliquerTarif(r, null);
        r.setStatut(StatutReservation.EN_ATTENTE);
        return ReservationResponse.from(reservationRepository.save(r));
    }

    // ---------- READ ----------
    @Transactional(readOnly = true)
    public ReservationResponse consulter(Long id) {
        return ReservationResponse.from(trouver(id));
    }

    @Transactional(readOnly = true)
    public Page<ReservationResponse> rechercher(Long clientId, Long vehiculeId, StatutReservation statut,
                                                LocalDate dateDebut, LocalDate dateFin, Pageable pageable) {
        return reservationRepository
                .rechercher(clientId, vehiculeId, statut, dateDebut, dateFin, pageable)
                .map(ReservationResponse::from);
    }

    @Transactional(readOnly = true)
    public boolean estDisponible(Long vehiculeId, LocalDate debut, LocalDate fin) {
        verifierDates(debut, fin);
        VehiculeDto vehicule = vehiculeClient.getVehicule(vehiculeId);
        if (vehicule != null && isVehiculeIndisponible(vehicule.statut())) {
            return false;
        }
        return !reservationRepository.existsChevauchement(vehiculeId, debut, fin, STATUTS_BLOQUANTS, null)
                && !demandeAttenteRepository.existsOffreActive(vehiculeId, debut, fin, LocalDateTime.now());
    }

    /** Historique complet des réservations d'un client (tous statuts), paginé. */
    @Transactional(readOnly = true)
    public Page<ReservationResponse> historiqueClient(Long clientId, Pageable pageable) {
        return rechercher(clientId, null, null, null, null, pageable);
    }

    /** Réservations en cours d'un client : EN_ATTENTE et CONFIRMEE uniquement, les plus récentes d'abord. */
    @Transactional(readOnly = true)
    public List<ReservationResponse> reservationsEnCours(Long clientId) {
        return reservationRepository
                .findByClientIdAndStatutIn(clientId, STATUTS_BLOQUANTS, Sort.by(Sort.Direction.DESC, "dateDebut"))
                .stream()
                .map(ReservationResponse::from)
                .toList();
    }

    /**
     * Pour maintenance-service : le véhicule a-t-il une réservation EN_ATTENTE ou CONFIRMEE
     * (y compris une location en cours) qui n'est pas finie aujourd'hui ? Renvoie la plus proche.
     */
    @Transactional(readOnly = true)
    public ReservationConflitResponse conflits(Long vehiculeId) {
        return reservationRepository
                .findFirstByVehiculeIdAndStatutInAndDateFinGreaterThanEqualOrderByDateDebutAsc(
                        vehiculeId, STATUTS_BLOQUANTS, LocalDate.now())
                .map(r -> new ReservationConflitResponse(r.getIdReservation(), vehiculeId, true,
                        "Véhicule " + vehiculeId + " réservé du " + r.getDateDebut() + " au " + r.getDateFin()
                                + " (réservation " + r.getIdReservation() + ", " + r.getStatut() + ")"))
                .orElseGet(() -> new ReservationConflitResponse(null, vehiculeId, false,
                        "Aucune réservation active pour le véhicule " + vehiculeId));
    }

    // ---------- UPDATE ----------
    /** Modification intelligente : revérifie la disponibilité et recalcule le montant. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ReservationResponse modifier(Long id, ReservationRequest req) {
        Reservation r = trouver(id);
        if (r.getStatut() != StatutReservation.EN_ATTENTE && r.getStatut() != StatutReservation.CONFIRMEE) {
            throw new ConflictException("Une réservation " + r.getStatut() + " ne peut plus être modifiée");
        }
        Optional<Contrat> contrat = contratRepository.findByReservationIdReservation(id);
        if (contrat.map(Contrat::estSigne).orElse(false)) {
            throw new ConflictException("Le contrat de cette réservation est signé : ses conditions ne peuvent plus "
                    + "être modifiées (seule une prolongation, par avenant, est possible)");
        }
        verifierDates(req.dateDebut(), req.dateFin());
        if (!req.dateDebut().equals(r.getDateDebut())) {
            verifierDebutPasPasse(req.dateDebut());
        }
        verifierReferencesExternes(req);
        // Même voiture : le prix convenu est conservé ; autre voiture : son tarif officiel
        BigDecimal prixJournalier = req.vehiculeId().equals(r.getVehiculeId()) ? r.getPrixJournalier()
                : tarifService.prixJournalier(req.vehiculeId(), req.prixJournalier());
        verifierDisponibilite(req.vehiculeId(), req.dateDebut(), req.dateFin(), id);

        if (!req.vehiculeId().equals(r.getVehiculeId())) {
            // Le client choisit lui-même une autre voiture : ce n'est plus un remplacement par l'agence
            r.setVehiculeIdInitial(null);
            r.setDateSurclassement(null);
        }
        Long ancienVehiculeId = r.getVehiculeId();
        r.setClientId(req.clientId());
        r.setVehiculeId(req.vehiculeId());
        r.setAgenceRetraitId(req.agenceRetraitId());
        r.setAgenceRetourId(req.agenceRetourId() != null ? req.agenceRetourId() : req.agenceRetraitId());
        r.setDateDebut(req.dateDebut());
        r.setDateFin(req.dateFin());
        r.setPrixJournalier(prixJournalier);
        appliquerTarif(r, id);
        // Contrat établi mais pas encore signé : il suit la réservation
        contratRepository.findByReservationIdReservation(id).ifPresent(c -> {
            c.setDateFinPrevue(r.getDateFin());
            c.setMontantTotal(r.getMontantEstime());
            c.annulerCodeSignature();
        });
        if (r.getStatut() == StatutReservation.CONFIRMEE) {
            optionService.verifierAvantConfirmation(r);   // nouveau véhicule SUV : l'assurance reste obligatoire
        }
        // Les anciennes dates / l'ancien véhicule sont peut-être attendus par la liste d'attente
        signalerVehiculeLibere(ancienVehiculeId);
        return ReservationResponse.from(reservationRepository.save(r));
    }

    /**
     * Prolongation : repousse date_fin si le véhicule est libre sur les jours ajoutés.
     * Recalcule montant_estime et, si un contrat existe, met à jour date_fin_prevue et montant_total.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ReservationResponse prolonger(Long id, ProlongationRequest req) {
        Reservation r = trouver(id);
        if (r.getStatut() != StatutReservation.EN_ATTENTE && r.getStatut() != StatutReservation.CONFIRMEE) {
            throw new ConflictException("Une réservation " + r.getStatut() + " ne peut pas être prolongée");
        }
        LocalDate nouvelleFin = req.nouvelleDateFin();
        if (!nouvelleFin.isAfter(r.getDateFin())) {
            throw new BadRequestException("La nouvelle date de fin doit être après la date de fin actuelle ("
                    + r.getDateFin() + ")");
        }
        verifierDuree(r.getDateDebut(), nouvelleFin);
        // Seuls les jours ajoutés doivent être libres (la réservation courante est exclue de la recherche)
        verifierDisponibilite(r.getVehiculeId(), r.getDateFin().plusDays(1), nouvelleFin, id);

        r.setDateFin(nouvelleFin);
        // Les frais d'aller simple fixés à la réservation sont conservés ; les options sont recomptées sur les jours ajoutés
        r.setMontantEstime(calculerMontant(r.getDateDebut(), nouvelleFin, r.getPrixJournalier())
                .add(fraisAllerSimple(r))
                .add(optionService.recalculer(r)));

        // Option A : le contrat existant suit la réservation ; s'il est signé, c'est un avenant (nouveau sceau)
        contratRepository.findByReservationIdReservation(id).ifPresent(c -> {
            c.setDateFinPrevue(nouvelleFin);
            c.setMontantTotal(r.getMontantEstime());
            c.annulerCodeSignature();
            signatureService.sceller(c);
        });
        return ReservationResponse.from(reservationRepository.save(r));
    }

    public ReservationResponse confirmer(Long id) {
        Reservation r = trouver(id);
        if (r.getStatut() != StatutReservation.EN_ATTENTE) {
            throw new ConflictException("Seule une réservation EN_ATTENTE peut être confirmée");
        }
        optionService.verifierAvantConfirmation(r);   // ex. assurance tous risques obligatoire pour un SUV
        r.setStatut(StatutReservation.CONFIRMEE);
        ApresCommit.executer(() -> reservationProducer.publierReservationConfirmee(r));
        return ReservationResponse.from(r);
    }

    public ReservationResponse annuler(Long id) {
        Reservation r = trouver(id);
        if (r.getStatut() != StatutReservation.EN_ATTENTE && r.getStatut() != StatutReservation.CONFIRMEE) {
            throw new ConflictException("La réservation est déjà " + r.getStatut());
        }
        // Le contrat est clôturé avec la réservation, sinon il apparaîtrait plus tard comme un retard
        contratRepository.findByReservationIdReservation(id).ifPresent(c -> {
            if (c.getKilometrageDepart() != null) {
                throw new ConflictException("Le véhicule est déjà parti : la réservation ne peut plus être annulée");
            }
            c.setStatut(StatutContrat.RESILIE);
        });
        LocalDateTime maintenant = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);   // la date gardée est celle du calcul
        r.setDateAnnulation(maintenant);
        r.setFraisAnnulation(calculerFraisAnnulation(r.getDateDebut(), r.getMontantEstime(), maintenant));
        r.setMotifAnnulation(MotifAnnulation.CLIENT);
        r.setStatut(StatutReservation.ANNULEE);
        ApresCommit.executer(() -> reservationProducer.publierReservationAnnulee(r));
        signalerVehiculeLibere(r.getVehiculeId());
        return ReservationResponse.from(r);
    }

    /**
     * Expiration automatique : toutes les heures (à hh:00), les réservations EN_ATTENTE
     * non confirmées 24 h après leur création passent à ANNULEE, ce qui libère le véhicule.
     * Pas de pénalité : l'annulation vient du système, pas du client.
     */
    @Scheduled(cron = "0 0 * * * *")
    public void expirerReservationsEnAttente() {
        LocalDateTime limite = LocalDateTime.now().minus(DELAI_EXPIRATION_EN_ATTENTE);
        List<Reservation> expirees = reservationRepository
                .findByStatutAndDateReservationBefore(StatutReservation.EN_ATTENTE, limite);
        for (Reservation r : expirees) {
            r.setStatut(StatutReservation.ANNULEE);
            r.setFraisAnnulation(BigDecimal.ZERO.setScale(2));
            r.setMotifAnnulation(MotifAnnulation.EXPIRATION);
            r.setDateAnnulation(LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS));
            ApresCommit.executer(() -> reservationProducer.publierReservationAnnulee(r));
            signalerVehiculeLibere(r.getVehiculeId());
        }
        if (!expirees.isEmpty()) {
            log.info("{} réservation(s) EN_ATTENTE expirée(s) et annulée(s) : {}", expirees.size(),
                    expirees.stream().map(Reservation::getIdReservation).toList());
        }
    }

    /**
     * Rappel automatique : chaque jour à 8 h, un événement "reservation.rappel" est publié pour
     * chaque réservation CONFIRMEE qui commence le lendemain. La tâche ne tournant qu'une fois
     * par jour et ne visant que "demain", chaque réservation reçoit un seul rappel.
     *
     * @return le nombre de rappels envoyés
     */
    @Scheduled(cron = "0 0 8 * * *")
    public int envoyerRappelsVeilleDepart() {
        LocalDate demain = LocalDate.now().plusDays(1);
        List<Reservation> aRappeler = reservationRepository
                .findByStatutAndDateDebut(StatutReservation.CONFIRMEE, demain);
        ApresCommit.executer(() -> aRappeler.forEach(reservationProducer::publierRappel));
        if (!aRappeler.isEmpty()) {
            log.info("{} rappel(s) de départ envoyé(s) pour le {} : {}", aRappeler.size(), demain,
                    aRappeler.stream().map(Reservation::getIdReservation).toList());
        }
        return aRappeler.size();
    }

    // ---------- DELETE ----------
    public void supprimer(Long id) {
        Reservation r = trouver(id);
        if (contratRepository.existsByReservationIdReservation(id)) {
            throw new ConflictException("Impossible de supprimer : un contrat est lié à cette réservation");
        }
        if (r.getStatut() == StatutReservation.CONFIRMEE) {
            throw new ConflictException("Annulez d'abord la réservation confirmée");
        }
        optionService.supprimerPour(id);
        reservationRepository.delete(r);
        signalerVehiculeLibere(r.getVehiculeId());
    }

    // ---------- Helpers ----------
    Reservation trouver(Long id) {
        return reservationRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Réservation introuvable : " + id));
    }

    /**
     * montant_estime = location (avec remise longue durée) + frais d'aller simple + options.
     * Les frais d'aller simple dépendent de la situation de l'agence de retour le jour du retour
     * (bonus si elle manque de véhicules, forfait majoré si elle en a trop).
     */
    private void appliquerTarif(Reservation r, Long reservationExclueId) {
        BigDecimal location = calculerMontant(r.getDateDebut(), r.getDateFin(), r.getPrixJournalier());
        BigDecimal frais = flotteService.tarifAllerSimple(r.getAgenceRetraitId(), r.getAgenceRetourId(),
                r.getDateFin(), location, reservationExclueId).fraisAllerSimple();
        r.setFraisAllerSimple(frais);
        // Options : prix recompté sur les nouvelles dates, stock revérifié dans la (nouvelle) agence de retrait
        r.setMontantEstime(location.add(frais).add(optionService.recalculer(r)));
    }

    private static BigDecimal fraisAllerSimple(Reservation r) {
        return r.getFraisAllerSimple() != null ? r.getFraisAllerSimple() : BigDecimal.ZERO;
    }

    private void verifierDates(LocalDate debut, LocalDate fin) {
        if (fin.isBefore(debut)) {
            throw new BadRequestException("La date de fin doit être après la date de début");
        }
        verifierDuree(debut, fin);
    }

    /** Protège des fautes de frappe dans l'année. */
    static void verifierDuree(LocalDate debut, LocalDate fin) {
        if (fin.isAfter(debut.plusYears(1))) {
            throw new BadRequestException("Une location dure un an au maximum : vérifiez l'année");
        }
    }

    private void verifierDebutPasPasse(LocalDate debut) {
        if (debut.isBefore(LocalDate.now())) {
            throw new BadRequestException("La date de début est déjà passée");
        }
    }

    private void verifierDisponibilite(Long vehiculeId, LocalDate debut, LocalDate fin, Long excludeId) {
        verrouVehiculeRepository.verrouiller(vehiculeId);
        if (reservationRepository.existsChevauchement(vehiculeId, debut, fin, STATUTS_BLOQUANTS, excludeId)) {
            throw new ConflictException("Le véhicule " + vehiculeId + " est déjà réservé sur cette période");
        }
        if (demandeAttenteRepository.existsOffreActive(vehiculeId, debut, fin, LocalDateTime.now())) {
            throw new ConflictException("Le véhicule " + vehiculeId
                    + " est réservé temporairement pour un client de la liste d'attente sur cette période");
        }
    }

    /** Après validation en base : la liste d'attente regarde si un client attend ce véhicule. */
    private void signalerVehiculeLibere(Long vehiculeId) {
        ApresCommit.executer(() -> evenementsInternes.publishEvent(new VehiculeLibereEvent(vehiculeId)));
    }

    /**
     * Vérifie auprès des autres microservices (OpenFeign) que le véhicule est opérationnel et stationné à l'agence,
     * que le client n'est pas bloqué, et que les agences/points de retrait & retour sont ouverts et autorisés.
     * Un 404 distant donne un 404 ici ; si un service est arrêté, son fallback laisse passer (mode dégradé).
     */
    private void verifierReferencesExternes(ReservationRequest req) {
        VehiculeDto vehicule = vehiculeClient.getVehicule(req.vehiculeId());
        if (vehicule != null) {
            log.debug("Véhicule {} vérifié : {} {} ({})", req.vehiculeId(),
                    vehicule.marque(), vehicule.modele(), vehicule.statut());
            if (isVehiculeIndisponible(vehicule.statut())) {
                throw new ConflictException("Le véhicule " + req.vehiculeId() + " est actuellement "
                        + vehicule.statut() + " et ne peut pas être réservé");
            }
            if (vehicule.idAgence() != null && !Objects.equals(vehicule.idAgence(), req.agenceRetraitId())) {
                throw new ConflictException("Ce véhicule est stationné dans une autre agence (agence #"
                        + vehicule.idAgence() + ") et non à l'agence de retrait #" + req.agenceRetraitId());
            }
            if (req.pointRetraitId() != null && vehicule.idPointRetrait() != null
                    && !Objects.equals(vehicule.idPointRetrait(), req.pointRetraitId())) {
                throw new ConflictException("Ce véhicule est rattaché à un autre point de retrait (#"
                        + vehicule.idPointRetrait() + ")");
            }
        }

        Map<String, Object> user = userClient.getUser(req.clientId());
        if (user != null && user.get("statut") != null) {
            String userStatus = String.valueOf(user.get("statut")).trim().toUpperCase();
            if ("BLOCKED".equals(userStatus) || "BLOQUE".equals(userStatus) || "INACTIVE".equals(userStatus)) {
                throw new ConflictException("Le compte client est bloqué : réservation refusée");
            }
        }

        Map<String, Object> agenceRetrait = agenceClient.getAgence(req.agenceRetraitId());
        if (agenceRetrait != null) {
            Object statutRetrait = agenceRetrait.get("statut");
            if (statutRetrait != null && !"ACTIVE".equalsIgnoreCase(String.valueOf(statutRetrait))) {
                throw new ConflictException("L'agence de retrait est actuellement indisponible (" + statutRetrait + ")");
            }
            Map<String, Object> ouverture = agenceClient.verifierOuverture(
                    req.agenceRetraitId(), req.dateDebut().atTime(10, 0).toString());
            if (ouverture != null && Boolean.FALSE.equals(ouverture.get("ouverte"))) {
                throw new ConflictException(String.valueOf(
                        ouverture.getOrDefault("raison", "L'agence de retrait est fermée à la date demandée")));
            }
        }

        if (req.pointRetraitId() != null) {
            Map<String, Object> ptRetrait = agenceClient.getPointRetrait(req.agenceRetraitId(), req.pointRetraitId());
            if (ptRetrait != null) {
                if (Boolean.FALSE.equals(ptRetrait.get("actif"))) {
                    throw new ConflictException("Le point de retrait sélectionné est inactif");
                }
                if (Boolean.FALSE.equals(ptRetrait.get("retraitAutorise"))) {
                    throw new ConflictException("Ce point de retrait n'autorise pas la prise en charge");
                }
            }
        }

        long retourAgenceId = req.agenceRetourId() != null ? req.agenceRetourId() : req.agenceRetraitId();
        Map<String, Object> agenceRetour = retourAgenceId == req.agenceRetraitId()
                ? agenceRetrait
                : agenceClient.getAgence(retourAgenceId);
        if (agenceRetour != null) {
            Object statutRetour = agenceRetour.get("statut");
            if (statutRetour != null && !"ACTIVE".equalsIgnoreCase(String.valueOf(statutRetour))) {
                throw new ConflictException("L'agence de retour est actuellement indisponible (" + statutRetour + ")");
            }
        }

        boolean differentAgency = retourAgenceId != req.agenceRetraitId();
        boolean autreVille = differentAgency;
        if (differentAgency && agenceRetrait != null && agenceRetour != null
                && agenceRetrait.get("ville") != null && agenceRetour.get("ville") != null) {
            autreVille = !String.valueOf(agenceRetrait.get("ville"))
                    .equalsIgnoreCase(String.valueOf(agenceRetour.get("ville")));
        }

        if (differentAgency) {
            Map<String, Object> retourCheck = agenceClient.verifierRetourAutorise(retourAgenceId, autreVille);
            if (retourCheck != null && Boolean.FALSE.equals(retourCheck.get("autorise"))) {
                throw new ConflictException(String.valueOf(
                        retourCheck.getOrDefault("raison", "Le retour vers cette agence n'est pas autorisé")));
            }
        }

        if (req.pointRetourId() != null) {
            Map<String, Object> ptRetour = agenceClient.getPointRetrait(retourAgenceId, req.pointRetourId());
            if (ptRetour != null) {
                if (Boolean.FALSE.equals(ptRetour.get("actif"))) {
                    throw new ConflictException("Le point de retour sélectionné est inactif");
                }
                if (Boolean.FALSE.equals(ptRetour.get("retourAutorise"))) {
                    throw new ConflictException("Ce point de retour n'autorise pas la restitution");
                }
                if (autreVille && Boolean.FALSE.equals(ptRetour.get("autreVilleAutorise"))) {
                    throw new ConflictException("Ce point de retour n'accepte pas les retours inter-villes");
                }
            }
        }
    }

    private static boolean isVehiculeIndisponible(String statut) {
        return statut != null
                && ("EN_MAINTENANCE".equalsIgnoreCase(statut.trim())
                || "HORS_SERVICE".equalsIgnoreCase(statut.trim()));
    }

    /**
     * Montant estimé =(nombre de jours × prix_journalier) − remise longue durée.
     * Les deux bornes comptent (même jour = 1 jour).
     * Remise : moins de 7 jours = 0 % ; à partir de 7 jours = 5 % ; à partir de 14 jours = 10 %.
     */
    static BigDecimal calculerMontant(LocalDate debut, LocalDate fin, BigDecimal prixJournalier) {
        long jours = ChronoUnit.DAYS.between(debut, fin) + 1;
        BigDecimal montantBrut = prixJournalier.multiply(BigDecimal.valueOf(jours));
        BigDecimal remise = montantBrut
                .multiply(BigDecimal.valueOf(tauxRemisePourcent(jours)))
                .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        return montantBrut.subtract(remise).setScale(2, RoundingMode.HALF_UP);
    }

    /** Délai minimal avant le début de la location pour une annulation gratuite. */
    static final Duration DELAI_ANNULATION_GRATUITE = Duration.ofHours(48);

    /** Pénalité appliquée en cas d'annulation tardive (en % du montant estimé). */
    static final int TAUX_PENALITE_ANNULATION_POURCENT = 20;

    /**
     * Pénalité d'annulation :
     * plus de 48 h avant le début (date_debut à 00:00) = gratuite ;
     * 48 h ou moins (y compris après le début) = 20 % du montant estimé.
     */
    static BigDecimal calculerFraisAnnulation(LocalDate dateDebut, BigDecimal montantEstime, LocalDateTime maintenant) {
        Duration avantDebut = Duration.between(maintenant, dateDebut.atStartOfDay());
        if (avantDebut.compareTo(DELAI_ANNULATION_GRATUITE) > 0) {
            return BigDecimal.ZERO.setScale(2);
        }
        return montantEstime
                .multiply(BigDecimal.valueOf(TAUX_PENALITE_ANNULATION_POURCENT))
                .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
    }

    /** Taux de remise (en %) selon la durée de location en jours. */
    static int tauxRemisePourcent(long jours) {
        if (jours >= 14) {
            return 10;
        }
        if (jours >= 7) {
            return 5;
        }
        return 0;
    }
}