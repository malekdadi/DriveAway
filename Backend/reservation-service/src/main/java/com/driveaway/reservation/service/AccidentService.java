package com.driveaway.reservation.service;

import com.driveaway.reservation.client.VehiculeClient;
import com.driveaway.reservation.client.VehiculeDto;
import com.driveaway.reservation.config.RabbitMQConfig;
import com.driveaway.reservation.dto.accident.DeclarationAccidentRequest;
import com.driveaway.reservation.dto.accident.DossierAccidentResponse;
import com.driveaway.reservation.dto.accident.FicheAccidentResponse;
import com.driveaway.reservation.exception.BadRequestException;
import com.driveaway.reservation.exception.ConflictException;
import com.driveaway.reservation.exception.ResourceNotFoundException;
import com.driveaway.reservation.ia.AnalyseImpossibleException;
import com.driveaway.reservation.ia.LecteurRecitAccident;
import com.driveaway.reservation.ia.RecitLu;
import com.driveaway.reservation.messaging.AccidentEvenement;
import com.driveaway.reservation.messaging.ReservationProducer;
import com.driveaway.reservation.model.Contrat;
import com.driveaway.reservation.model.DossierAccident;
import com.driveaway.reservation.model.StatutAccident;
import com.driveaway.reservation.model.StatutContrat;
import com.driveaway.reservation.repository.ContratRepository;
import com.driveaway.reservation.repository.DossierAccidentRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * Déclaration d'accident pendant une location.
 * <ol>
 *   <li>Le client raconte : l'IA gratuite recopie le jour, le lieu et les dégâts dans une fiche.</li>
 *   <li>Ce service écarte ce que l'IA a inventé, calcule la vraie date et demande ce qui manque.</li>
 *   <li>Le client vérifie la fiche et l'envoie : un dossier est ouvert, l'agence est prévenue.</li>
 *   <li>Voiture immobilisée : en maintenance tout de suite. Sinon elle y passe au retour (ContratService),
 *       et redevient disponible quand l'agence clôture le dossier.</li>
 * </ol>
 * IA arrêtée : le client remplit la fiche lui-même, le reste ne change pas.
 */
@Service
@Transactional
public class AccidentService {

    private static final Logger log = LoggerFactory.getLogger(AccidentService.class);
    private static final DateTimeFormatter JOUR = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    /** Adresse de l'agence dans notification-service. */
    private static final String ADMIN = "admin@driveaway.tn";

    private final LecteurRecitAccident lecteur;
    private final ContratRepository contratRepository;
    private final DossierAccidentRepository dossierRepository;
    private final VehiculeClient vehiculeClient;
    private final ReservationProducer reservationProducer;

    public AccidentService(LecteurRecitAccident lecteur, ContratRepository contratRepository,
                           DossierAccidentRepository dossierRepository, VehiculeClient vehiculeClient,
                           ReservationProducer reservationProducer) {
        this.lecteur = lecteur;
        this.contratRepository = contratRepository;
        this.dossierRepository = dossierRepository;
        this.vehiculeClient = vehiculeClient;
        this.reservationProducer = reservationProducer;
    }

    /** Pré-remplit la fiche sans rien enregistrer. Pas de transaction pendant l'appel à l'IA. */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public FicheAccidentResponse analyser(Long reservationId, String recit) {
        Contrat c = contratEnCours(reservationId);
        RecitLu lu;
        boolean iaDisponible = true;
        try {
            lu = lecteur.lire(recit);
        } catch (AnalyseImpossibleException e) {
            log.warn("Récit d'accident non lu par l'IA : {}", e.getMessage());
            lu = new RecitLu("", "", List.of());
            iaDisponible = false;
        }
        LocalDate aujourdhui = LocalDate.now();
        // Le jour repéré par l'IA (« loué lundi, accident hier »), sinon le premier trouvé dans le récit
        LocalDate date = RecitAccident.contient(recit, lu.quand()) ? RecitAccident.date(lu.quand(), aujourdhui) : null;
        if (date == null) {
            date = RecitAccident.date(recit, aujourdhui);
        }
        String lieu = RecitAccident.contient(recit, lu.lieu()) ? lu.lieu().trim() : null;
        List<String> degats = lu.degats().stream().map(String::trim)
                .filter(d -> d.length() <= 150 && RecitAccident.contientMots(recit, d))
                .filter(d -> RecitAccident.roulable(d) == null)   // « ne démarre plus » a déjà sa case
                .distinct().toList();
        Boolean blesses = RecitAccident.blesses(recit);
        Boolean roulable = RecitAccident.roulable(recit);

        List<String> questions = new ArrayList<>();
        if (date == null) {
            questions.add("Quel jour a eu lieu l'accident ?");
        }
        if (lieu == null) {
            questions.add("Où a eu lieu l'accident ?");
        }
        if (degats.isEmpty()) {
            questions.add("Qu'est-ce qui est abîmé sur la voiture ?");
        }
        if (blesses == null) {
            questions.add("Y a-t-il des blessés ?");
        }
        if (roulable == null) {
            questions.add("La voiture roule-t-elle encore ?");
        }
        return new FicheAccidentResponse(iaDisponible, date, lieu, degats, blesses, roulable, questions,
                date == null ? null : horsLocation(c, date));
    }

    /** Le client envoie la fiche vérifiée : le dossier est ouvert. */
    public DossierAccidentResponse declarer(Long reservationId, DeclarationAccidentRequest req) {
        Contrat c = contratEnCours(reservationId);
        String refus = horsLocation(c, req.dateAccident());
        if (refus != null) {
            throw new BadRequestException(refus);
        }
        if (dossierRepository.existsByContratIdContratAndDateAccidentAndStatut(c.getIdContrat(), req.dateAccident(),
                StatutAccident.OUVERT)) {
            throw new ConflictException("Un accident est déjà déclaré pour le " + req.dateAccident().format(JOUR));
        }
        Long vehiculeId = c.getReservation().getVehiculeId();
        DossierAccident d = new DossierAccident();
        d.setContrat(c);
        d.setVehiculeId(vehiculeId);
        d.setRecit(req.recit().trim());
        d.setDateAccident(req.dateAccident());
        d.setLieu(req.lieu().trim());
        d.setDegats(new ArrayList<>(req.degats().stream().map(String::trim).toList()));
        d.setBlesses(req.blesses());
        d.setRoulable(req.roulable());
        d.setDateDeclaration(LocalDateTime.now());
        dossierRepository.save(d);

        DossierAccidentResponse reponse = DossierAccidentResponse.from(d);
        AccidentEvenement evenement = evenement(reponse);
        ApresCommit.executer(() -> {
            reservationProducer.publierAccident(evenement);
            if (!reponse.roulable()) {
                // Le contrôle automatique remplace alors la voiture pour les prochains clients
                vehiculeClient.changerStatut(vehiculeId, VehiculeClient.STATUT_EN_MAINTENANCE);
            }
        });
        log.info("Dossier {} ouvert pour la réservation {} (blessés : {}, roulable : {})", reponse.numero(),
                reservationId, d.isBlesses(), d.isRoulable());
        return reponse;
    }

    @Transactional(readOnly = true)
    public List<DossierAccidentResponse> parReservation(Long reservationId) {
        return dossierRepository.findByContratReservationIdReservationOrderByIdDossierDesc(reservationId).stream()
                .map(DossierAccidentResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public List<DossierAccidentResponse> lister(StatutAccident statut) {
        return dossierRepository.lister(statut).stream().map(DossierAccidentResponse::from).toList();
    }

    /** L'agence a contrôlé la voiture rendue : elle peut être relouée. */
    public DossierAccidentResponse cloturer(Long id) {
        DossierAccident d = dossierRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Dossier d'accident introuvable : " + id));
        if (d.getStatut() == StatutAccident.CLOS) {
            throw new ConflictException("Ce dossier est déjà clos");
        }
        Contrat c = d.getContrat();
        if (c.getStatut() == StatutContrat.EN_COURS) {
            throw new ConflictException("La voiture n'est pas encore rendue : enregistrez d'abord son retour");
        }
        d.setStatut(StatutAccident.CLOS);
        d.setDateCloture(LocalDateTime.now());
        dossierRepository.flush();
        if (!dossierRepository.existsByContratIdContratAndStatut(c.getIdContrat(), StatutAccident.OUVERT)) {
            Long vehiculeId = d.getVehiculeId();
            Integer km = c.getKilometrageRetour();
            ApresCommit.executer(() -> remettreEnLocation(vehiculeId, km));
        }
        return DossierAccidentResponse.from(d);
    }

    // ---------- Helpers ----------

    /** Fin de location reportée depuis le retour ; rien à faire si la voiture a déjà un autre statut. */
    private void remettreEnLocation(Long vehiculeId, Integer km) {
        VehiculeDto v = vehiculeClient.getVehicule(vehiculeId);
        if (v != null && !VehiculeClient.STATUT_EN_MAINTENANCE.equals(v.statut())) {
            return;
        }
        reservationProducer.publierLocationTerminee(vehiculeId, km);
        vehiculeClient.changerStatut(vehiculeId, VehiculeClient.STATUT_DISPONIBLE);
    }

    private Contrat contratEnCours(Long reservationId) {
        Contrat c = contratRepository.findByReservationIdReservation(reservationId)
                .orElseThrow(() -> new ResourceNotFoundException("Pas de contrat pour la réservation " + reservationId));
        if (c.getStatut() != StatutContrat.EN_COURS || c.getKilometrageDepart() == null) {
            throw new ConflictException("Un accident se déclare pendant la location, quand vous avez la voiture");
        }
        return c;
    }

    /** Message de refus si la date n'est pas pendant la location, sinon null. */
    private static String horsLocation(Contrat c, LocalDate date) {
        LocalDate debut = c.getDateDebutEffective();
        if (date.isAfter(LocalDate.now())) {
            return "Le " + date.format(JOUR) + " n'est pas encore passé : vérifiez la date de l'accident";
        }
        if (debut != null && date.isBefore(debut)) {
            return "Le " + date.format(JOUR) + " est hors de la location : vous avez la voiture depuis le "
                    + debut.format(JOUR);
        }
        return null;
    }

    private static AccidentEvenement evenement(DossierAccidentResponse d) {
        String message = "Réservation n° " + d.reservationId() + ", le " + d.dateAccident().format(JOUR) + " à "
                + d.lieu() + " : " + String.join(", ", d.degats()) + ". "
                + (d.roulable() ? "La voiture roule encore." : "Voiture immobilisée.");
        return new AccidentEvenement(RabbitMQConfig.ACCIDENT_DECLARE, ADMIN,
                d.blesses() ? "URGENT : accident avec blessé" : "Accident déclaré", message, "RESERVATION",
                "reservation-service", d.idDossier(), d.reservationId(), d.clientId(), d.vehiculeId(),
                d.dateAccident(), d.blesses(), d.roulable(), d.dateDeclaration());
    }
}
