package com.driveaway.reservation.service;

import com.driveaway.reservation.client.VehiculeClient;
import com.driveaway.reservation.dto.ChiffreAffairesResponse;
import com.driveaway.reservation.messaging.ReservationProducer;
import com.driveaway.reservation.dto.ContratEnRetardResponse;
import com.driveaway.reservation.dto.ContratRequest;
import com.driveaway.reservation.dto.ContratResponse;
import com.driveaway.reservation.dto.DepartRequest;
import com.driveaway.reservation.dto.RetourRequest;
import com.driveaway.reservation.exception.BadRequestException;
import com.driveaway.reservation.exception.ConflictException;
import com.driveaway.reservation.exception.ResourceNotFoundException;
import com.driveaway.reservation.model.*;
import com.driveaway.reservation.repository.ContratRepository;
import com.driveaway.reservation.repository.DossierAccidentRepository;
import org.springframework.beans.factory.annotation.Value;
import com.driveaway.reservation.repository.RapportEtatLieuxRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
@Transactional
public class ContratService {

    private final ContratRepository contratRepository;
    private final ReservationService reservationService;
    private final ContratPdfGenerator pdfGenerator;
    private final VehiculeClient vehiculeClient;
    private final ReservationProducer reservationProducer;
    private final OptionService optionService;
    private final BigDecimal cautionParDefaut;
    private final ApplicationEventPublisher evenementsInternes;
    private final VerificationPermisService verificationPermis;
    private final RapportEtatLieuxRepository rapportEtatLieuxRepository;
    private final DossierAccidentRepository dossierAccidentRepository;

    public ContratService(ContratRepository contratRepository, ReservationService reservationService,
                          ContratPdfGenerator pdfGenerator, VehiculeClient vehiculeClient,
                          ReservationProducer reservationProducer, OptionService optionService,
                          @Value("${driveaway.contrat.caution-par-defaut:500}") BigDecimal cautionParDefaut,
                          ApplicationEventPublisher evenementsInternes, VerificationPermisService verificationPermis,
                          RapportEtatLieuxRepository rapportEtatLieuxRepository,
                          DossierAccidentRepository dossierAccidentRepository) {
        this.contratRepository = contratRepository;
        this.reservationService = reservationService;
        this.pdfGenerator = pdfGenerator;
        this.vehiculeClient = vehiculeClient;
        this.reservationProducer = reservationProducer;
        this.optionService = optionService;
        this.cautionParDefaut = cautionParDefaut;
        this.evenementsInternes = evenementsInternes;
        this.verificationPermis = verificationPermis;
        this.rapportEtatLieuxRepository = rapportEtatLieuxRepository;
        this.dossierAccidentRepository = dossierAccidentRepository;
    }

    /** Contrat au format PDF (numéro, dates, montants). Retourne le numéro et les octets du document. */
    @Transactional(readOnly = true)
    public ContratPdf genererPdf(Long id) {
        Contrat c = trouver(id);
        return new ContratPdf(c.getNumeroContrat(), pdfGenerator.generer(c,
                optionService.consulter(c.getReservation().getIdReservation()).lignes(),
                rapportEtatLieuxRepository.findByContratId(id).orElse(null)));
    }

    public record ContratPdf(String numeroContrat, byte[] contenu) {
    }

    // ---------- CREATE ----------
    /**
     * Dernière étape du parcours client : la réservation EN_ATTENTE est confirmée (avec les mêmes contrôles
     * que pour l'agence, ex. assurance obligatoire) et son contrat est établi avec la caution par défaut.
     * Peut être rappelée sans risque : si le contrat existe déjà, il est simplement renvoyé.
     */
    public ContratResponse etablir(Long reservationId) {
        Reservation r = reservationService.trouver(reservationId);
        Optional<Contrat> existant = contratRepository.findByReservationIdReservation(reservationId);
        if (existant.isPresent()) {
            return ContratResponse.from(existant.get());
        }
        if (r.getStatut() == StatutReservation.EN_ATTENTE) {
            verificationPermis.exigerPermisClientValide(reservationId);   // avant de confirmer
        }
        if (r.getStatut() == StatutReservation.EN_ATTENTE) {
            reservationService.confirmer(reservationId);
        }
        return creer(new ContratRequest(reservationId, cautionParDefaut));
    }

    public ContratResponse creer(ContratRequest req) {
        Reservation r = reservationService.trouver(req.reservationId());
        if (r.getStatut() != StatutReservation.CONFIRMEE) {
            throw new ConflictException("Le contrat ne peut être établi que pour une réservation CONFIRMEE");
        }
        if (contratRepository.existsByReservationIdReservation(r.getIdReservation())) {
            throw new ConflictException("Un contrat existe déjà pour la réservation " + r.getIdReservation());
        }

        verificationPermis.exigerPermisClientValide(r.getIdReservation());

        Contrat c = new Contrat();
        c.setReservation(r);
        c.setNumeroContrat("TMP-" + UUID.randomUUID().toString().substring(0, 20));
        c.setDateCreation(LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS));
        c.setDateFinPrevue(r.getDateFin());                  // reprise de date_fin
        c.setMontantTotal(r.getMontantEstime());             // reprise de montant_estime
        c.setCaution(req.caution());
        c.setFraisRetard(BigDecimal.ZERO);
        c.setStatut(StatutContrat.EN_COURS);
        c = contratRepository.save(c);

        c.setNumeroContrat(String.format("CTR-%d-%06d", LocalDate.now().getYear(), c.getIdContrat()));
        return ContratResponse.from(c);
    }

    // ---------- READ ----------
    @Transactional(readOnly = true)
    public ContratResponse consulter(Long id) {
        return ContratResponse.from(trouver(id));
    }

    @Transactional(readOnly = true)
    public ContratResponse consulterParNumero(String numero) {
        return ContratResponse.from(contratRepository.findByNumeroContrat(numero)
                .orElseThrow(() -> new ResourceNotFoundException("Contrat introuvable : " + numero)));
    }

    @Transactional(readOnly = true)
    public ContratResponse consulterParReservation(Long reservationId) {
        return ContratResponse.from(contratRepository.findByReservationIdReservation(reservationId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Aucun contrat pour la réservation " + reservationId)));
    }

    @Transactional(readOnly = true)
    public Page<ContratResponse> lister(StatutContrat statut, Pageable pageable) {
        Page<Contrat> page = (statut == null)
                ? contratRepository.findAll(pageable)
                : contratRepository.findByStatut(statut, pageable);
        return page.map(ContratResponse::from);
    }

    /**
     * Retards : contrats EN_COURS dont date_fin_prevue est avant aujourd'hui,
     * c'est-à-dire des véhicules qui n'ont pas été rendus. Le plus ancien retard d'abord.
     */
    @Transactional(readOnly = true)
    public List<ContratEnRetardResponse> listerEnRetard() {
        LocalDate aujourdhui = LocalDate.now();
        return contratRepository.findByStatutAndDateFinPrevueAvant(StatutContrat.EN_COURS, aujourdhui)
                .stream()
                .filter(c -> c.getKilometrageDepart() != null)   // voiture jamais partie = rien à rendre
                .map(c -> {
                    Reservation r = c.getReservation();
                    long joursRetard = ChronoUnit.DAYS.between(c.getDateFinPrevue(), aujourdhui);
                    return new ContratEnRetardResponse(
                            c.getIdContrat(), c.getNumeroContrat(), r.getIdReservation(),
                            r.getClientId(), r.getVehiculeId(), r.getAgenceRetourId(),
                            c.getDateDebutEffective(), c.getDateFinPrevue(), joursRetard,
                            calculerFraisRetard(joursRetard, r.getPrixJournalier()));
                })
                .toList();
    }

    /**
     * Chiffre d'affaires d'une période : somme des montant_final des contrats TERMINE
     * dont la date de retour effective est comprise entre debut et fin (bornes incluses).
     */
    @Transactional(readOnly = true)
    public ChiffreAffairesResponse chiffreAffaires(LocalDate debut, LocalDate fin) {
        if (fin.isBefore(debut)) {
            throw new BadRequestException("fin doit être postérieure ou égale à debut");
        }
        BigDecimal total = contratRepository.sommeMontantFinal(StatutContrat.TERMINE, debut, fin);
        long nombre = contratRepository.compterParPeriode(StatutContrat.TERMINE, debut, fin);
        return new ChiffreAffairesResponse(debut, fin, nombre, total);
    }

    /**
     * Relance automatique : chaque jour à 9 h, un événement "contrat.retard" est publié pour chaque
     * contrat EN_COURS dont la date de fin prévue est dépassée, avec les jours de retard et les
     * frais déjà dus (ils augmentent chaque jour tant que le véhicule n'est pas rendu).
     *
     * @return le nombre de contrats en retard signalés
     */
    @Scheduled(cron = "0 0 9 * * *")
    @Transactional(readOnly = true)
    public int signalerContratsEnRetard() {
        List<ContratEnRetardResponse> enRetard = listerEnRetard();
        ApresCommit.executer(() -> enRetard.forEach(reservationProducer::publierContratRetard));
        return enRetard.size();
    }

    // ---------- UPDATE ----------
    /** Départ (contrat déjà signé électroniquement) : date réelle de départ, km de départ. */
    public ContratResponse enregistrerDepart(Long id, DepartRequest req) {
        Contrat c = trouver(id);
        exigerEnCours(c);
        if (c.getKilometrageDepart() != null) {
            throw new ConflictException("Le départ est déjà enregistré");
        }
        if (!c.estSigne()) {
            throw new ConflictException("Le contrat doit être signé électroniquement avant le départ du véhicule "
                    + "(POST /api/reservations/contrats/" + id + "/signature/code)");
        }
        // Option : pas de départ sans permis du client vérifié VALIDE (driveaway.ia.permis-obligatoire)
        verificationPermis.exigerPermisClientValide(c.getReservation().getIdReservation());
        // date_signature est fixée par la signature électronique (req.dateSignature est ignorée)
        c.setDateDebutEffective(req.dateDebutEffective() != null ? req.dateDebutEffective() : LocalDate.now());
        c.setKilometrageDepart(req.kilometrageDepart());

        // Après commit : le véhicule passe LOUE dans vehicule-service, avec son kilométrage de départ
        Long vehiculeId = c.getReservation().getVehiculeId();
        Integer km = req.kilometrageDepart();
        ApresCommit.executer(() -> {
            vehiculeClient.changerStatut(vehiculeId, VehiculeClient.STATUT_LOUE);
            vehiculeClient.changerKilometrage(vehiculeId, km);
        });
        return ContratResponse.from(c);
    }

    /** Retour : calcule frais_retard et montant_final, clôt le contrat et la réservation. */
    public ContratResponse enregistrerRetour(Long id, RetourRequest req) {
        Contrat c = trouver(id);
        exigerEnCours(c);
        if (c.getKilometrageDepart() == null) {
            throw new ConflictException("Enregistrez d'abord le départ du véhicule");
        }
        if (req.kilometrageRetour() < c.getKilometrageDepart()) {
            throw new BadRequestException("Le kilométrage au retour ne peut pas être plus petit qu'au départ ("
                    + c.getKilometrageDepart() + " km)");
        }
        LocalDate retour = req.dateRetourEffective() != null ? req.dateRetourEffective() : LocalDate.now();
        if (retour.isBefore(c.getDateDebutEffective())) {
            throw new BadRequestException("La date de retour ne peut pas être avant le départ");
        }

        c.setDateRetourEffective(retour);
        c.setKilometrageRetour(req.kilometrageRetour());

        // Frais de retard progressifs : 1er jour = 1 × prix journalier, jours suivants = 1,5 × prix journalier
        long joursRetard = Math.max(0, ChronoUnit.DAYS.between(c.getDateFinPrevue(), retour));
        BigDecimal frais = calculerFraisRetard(joursRetard, c.getReservation().getPrixJournalier());
        c.setFraisRetard(frais);
        c.setMontantFinal(c.getMontantTotal().add(frais));

        c.setStatut(StatutContrat.TERMINE);
        c.getReservation().setStatut(StatutReservation.TERMINEE);

        // Après commit : "vehiculeId:kmRetour" sur location.terminee + mise à jour directe du véhicule
        Long vehiculeId = c.getReservation().getVehiculeId();
        Integer km = req.kilometrageRetour();
        Long retourAgenceId = c.getReservation().getAgenceRetourId();
        Long retourPointId = c.getReservation().getPointRetourId();
        boolean relocated = retourAgenceId != null
                && (!retourAgenceId.equals(c.getReservation().getAgenceRetraitId()) || retourPointId != null);
        if (dossierAccidentRepository.existsByContratIdContratAndStatut(id, StatutAccident.OUVERT)) {
            // Accident déclaré : la voiture est contrôlée avant d'être relouée. "location.terminee" la rendrait
            // DISPONIBLE, ce message part donc à la clôture du dossier (AccidentService).
            ApresCommit.executer(() -> {
                vehiculeClient.changerStatut(vehiculeId, VehiculeClient.STATUT_EN_MAINTENANCE);
                vehiculeClient.changerKilometrage(vehiculeId, km);
                if (relocated) {
                    vehiculeClient.changerLocalisation(vehiculeId, retourAgenceId, retourPointId);
                }
            });
            return ContratResponse.from(c);
        }
        ApresCommit.executer(() -> {
            reservationProducer.publierLocationTerminee(vehiculeId, km);
            vehiculeClient.changerStatut(vehiculeId, VehiculeClient.STATUT_DISPONIBLE);
            vehiculeClient.changerKilometrage(vehiculeId, km);
            if (relocated) {
                vehiculeClient.changerLocalisation(vehiculeId, retourAgenceId, retourPointId);
            }
        });
        return ContratResponse.from(c);
    }

    public ContratResponse modifierCaution(Long id, BigDecimal caution) {
        Contrat c = trouver(id);
        exigerEnCours(c);
        if (c.estSigne()) {
            throw new ConflictException("La caution a été acceptée à la signature du contrat : elle ne peut plus "
                    + "être modifiée");
        }
        if (caution == null || caution.signum() < 0) {
            throw new BadRequestException("caution doit être >= 0");
        }
        c.setCaution(caution);
        c.annulerCodeSignature();
        return ContratResponse.from(c);
    }

    /**
     * Résiliation avant le départ du véhicule. Une fois le véhicule parti, il est chez le client :
     * le contrat se termine par l'enregistrement de son retour (sinon il resterait LOUE dans vehicule-service).
     */
    public ContratResponse resilier(Long id) {
        Contrat c = trouver(id);
        exigerEnCours(c);
        if (c.getKilometrageDepart() != null) {
            throw new ConflictException("Le véhicule est déjà parti : enregistrez son retour au lieu de résilier");
        }
        c.setStatut(StatutContrat.RESILIE);
        Reservation r = c.getReservation();
        r.setStatut(StatutReservation.ANNULEE);
        r.setMotifAnnulation(MotifAnnulation.RESILIATION);
        r.setDateAnnulation(LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS));
        ApresCommit.executer(() -> reservationProducer.publierReservationAnnulee(r));
        // Le véhicule se libère sur la période : la liste d'attente peut en profiter
        Long vehiculeId = r.getVehiculeId();
        ApresCommit.executer(() -> evenementsInternes.publishEvent(new VehiculeLibereEvent(vehiculeId)));
        return ContratResponse.from(c);
    }

    // ---------- DELETE ----------
    public void supprimer(Long id) {
        Contrat c = trouver(id);
        if (c.getStatut() == StatutContrat.EN_COURS && c.getKilometrageDepart() != null) {
            throw new ConflictException("Impossible de supprimer : le véhicule est parti, enregistrez d'abord son retour");
        }
        if (c.estSigne()) {
            // Le PDF signé porte un QR code : supprimer le contrat le ferait passer pour un faux
            throw new ConflictException("Un contrat signé électroniquement est conservé (vérification par QR code) : "
                    + "il ne peut pas être supprimé");
        }
        contratRepository.delete(c);
    }

    // ---------- Helpers ----------
    /**
     * Frais de retard progressifs :
     * - 1er jour de retard : 1 × prix journalier
     * - à partir du 2e jour : 1,5 × prix journalier par jour supplémentaire.
     * Ex. 100 DT/jour, 3 jours de retard : 100 + 150 + 150 = 400 DT.
     */
    static BigDecimal calculerFraisRetard(long joursRetard, BigDecimal prixJournalier) {
        if (joursRetard <= 0) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        BigDecimal premierJour = prixJournalier;
        BigDecimal joursSuivants = prixJournalier
                .multiply(new BigDecimal("1.5"))
                .multiply(BigDecimal.valueOf(joursRetard - 1));
        return premierJour.add(joursSuivants).setScale(2, RoundingMode.HALF_UP);
    }

    private Contrat trouver(Long id) {
        return contratRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Contrat introuvable : " + id));
    }

    private void exigerEnCours(Contrat c) {
        if (c.getStatut() != StatutContrat.EN_COURS) {
            throw new ConflictException("Le contrat est " + c.getStatut() + " : opération impossible");
        }
    }
}