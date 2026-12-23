package com.driveaway.reservation.service;

import com.driveaway.reservation.config.ListeAttenteProperties;
import com.driveaway.reservation.config.RabbitMQConfig;
import com.driveaway.reservation.dto.ReservationRequest;
import com.driveaway.reservation.dto.ReservationResponse;
import com.driveaway.reservation.dto.attente.DemandeAttenteResponse;
import com.driveaway.reservation.dto.attente.TraitementAttenteResponse;
import com.driveaway.reservation.exception.BadRequestException;
import com.driveaway.reservation.exception.ConflictException;
import com.driveaway.reservation.exception.ResourceNotFoundException;
import com.driveaway.reservation.messaging.AttenteOffreEvenement;
import com.driveaway.reservation.messaging.ReservationProducer;
import com.driveaway.reservation.model.DemandeAttente;
import com.driveaway.reservation.model.StatutDemandeAttente;
import com.driveaway.reservation.model.StatutReservation;
import com.driveaway.reservation.repository.DemandeAttenteRepository;
import com.driveaway.reservation.repository.ReservationRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Liste d'attente intelligente.
 * <ul>
 *   <li>Un client qui reçoit un 409 (véhicule déjà réservé) peut s'inscrire dans la file du véhicule.</li>
 *   <li>Dès qu'une réservation est annulée, expirée ou supprimée, le <b>premier inscrit</b> (FIFO) dont la
 *       période est maintenant libre reçoit une <b>offre limitée dans le temps</b> (2 h par défaut).
 *       Pendant ce délai, le véhicule lui est réservé : personne d'autre ne peut le prendre.</li>
 *   <li>S'il accepte, la réservation est créée. S'il refuse ou ne répond pas, l'offre passe au suivant.</li>
 * </ul>
 */
@Service
@Transactional(isolation = Isolation.READ_COMMITTED)   // voir VerrouVehiculeService
public class ListeAttenteService {

    private static final Logger log = LoggerFactory.getLogger(ListeAttenteService.class);

    private static final Set<StatutReservation> STATUTS_BLOQUANTS =
            EnumSet.of(StatutReservation.EN_ATTENTE, StatutReservation.CONFIRMEE);
    private static final Set<StatutDemandeAttente> STATUTS_ACTIFS =
            EnumSet.of(StatutDemandeAttente.EN_ATTENTE, StatutDemandeAttente.OFFRE_ENVOYEE);

    private final DemandeAttenteRepository demandeRepository;
    private final ReservationRepository reservationRepository;
    private final ReservationService reservationService;
    private final ReservationProducer reservationProducer;
    private final ListeAttenteProperties props;
    private final VerrouVehiculeService verrouVehicule;
    /** Transaction indépendante pour la réaction à un véhicule libéré (voir surVehiculeLibere). */
    private final TransactionTemplate transactionSeparee;

    public ListeAttenteService(DemandeAttenteRepository demandeRepository, ReservationRepository reservationRepository,
                               ReservationService reservationService, ReservationProducer reservationProducer,
                               ListeAttenteProperties props, VerrouVehiculeService verrouVehicule,
                               PlatformTransactionManager transactionManager) {
        this.demandeRepository = demandeRepository;
        this.reservationRepository = reservationRepository;
        this.reservationService = reservationService;
        this.reservationProducer = reservationProducer;
        this.props = props;
        this.verrouVehicule = verrouVehicule;
        this.transactionSeparee = new TransactionTemplate(transactionManager);
        this.transactionSeparee.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.transactionSeparee.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    // ---------- Côté client ----------

    /** Inscription dans la file : seulement si le véhicule est vraiment indisponible sur la période. */
    public DemandeAttenteResponse inscrire(ReservationRequest req) {
        if (req.dateFin().isBefore(req.dateDebut())) {
            throw new BadRequestException("dateFin doit être supérieure ou égale à dateDebut");
        }
        if (req.dateDebut().isBefore(LocalDate.now())) {
            throw new BadRequestException("dateDebut est déjà passée");
        }
        if (estLibre(req.vehiculeId(), req.dateDebut(), req.dateFin())) {
            throw new ConflictException("Le véhicule " + req.vehiculeId()
                    + " est libre sur cette période : réservez-le directement (POST /api/reservations)");
        }
        if (demandeRepository.existsDoublon(req.clientId(), req.vehiculeId(), req.dateDebut(), req.dateFin(),
                STATUTS_ACTIFS)) {
            throw new ConflictException("Le client " + req.clientId()
                    + " est déjà dans la liste d'attente de ce véhicule pour cette période");
        }
        DemandeAttente d = new DemandeAttente();
        d.setClientId(req.clientId());
        d.setVehiculeId(req.vehiculeId());
        d.setAgenceRetraitId(req.agenceRetraitId());
        d.setAgenceRetourId(req.agenceRetourId() != null ? req.agenceRetourId() : req.agenceRetraitId());
        d.setDateDebut(req.dateDebut());
        d.setDateFin(req.dateFin());
        d.setPrixJournalier(req.prixJournalier());
        d.setStatut(StatutDemandeAttente.EN_ATTENTE);
        demandeRepository.save(d);
        log.info("Client {} inscrit en liste d'attente du véhicule {} ({} → {}), position {}",
                d.getClientId(), d.getVehiculeId(), d.getDateDebut(), d.getDateFin(), position(d));
        return reponse(d);
    }

    @Transactional(readOnly = true)
    public DemandeAttenteResponse consulter(Long id) {
        return reponse(trouver(id));
    }

    @Transactional(readOnly = true)
    public List<DemandeAttenteResponse> rechercher(Long vehiculeId, Long clientId) {
        return demandeRepository.rechercher(vehiculeId, clientId).stream().map(this::reponse).toList();
    }

    /** Le client accepte l'offre : la réservation est créée (statut EN_ATTENTE, à confirmer comme les autres). */
    public DemandeAttenteResponse accepter(Long id) {
        DemandeAttente d = trouver(id);
        if (d.getStatut() != StatutDemandeAttente.OFFRE_ENVOYEE) {
            throw new ConflictException("Aucune offre en cours pour la demande " + id + " (statut : " + d.getStatut() + ")");
        }
        if (LocalDateTime.now().isAfter(d.getOffreExpireA())) {
            throw new ConflictException("L'offre a expiré le " + d.getOffreExpireA() + " : elle est passée au client suivant");
        }
        // L'offre n'est plus "active" : elle ne bloque plus le véhicule pour la création de la réservation
        d.setStatut(StatutDemandeAttente.ACCEPTEE);
        demandeRepository.saveAndFlush(d);

        ReservationResponse reservation = reservationService.creer(new ReservationRequest(d.getClientId(),
                d.getVehiculeId(), d.getAgenceRetraitId(), d.getAgenceRetourId(), d.getDateDebut(), d.getDateFin(),
                d.getPrixJournalier()));
        d.setReservationId(reservation.idReservation());
        log.info("Demande {} acceptée : réservation {} créée", id, reservation.idReservation());
        return reponse(d);
    }

    /** Le client refuse l'offre : elle passe immédiatement au suivant. */
    public DemandeAttenteResponse refuser(Long id) {
        DemandeAttente d = trouver(id);
        if (d.getStatut() != StatutDemandeAttente.OFFRE_ENVOYEE) {
            throw new ConflictException("Aucune offre en cours pour la demande " + id + " (statut : " + d.getStatut() + ")");
        }
        d.setStatut(StatutDemandeAttente.REFUSEE);
        demandeRepository.saveAndFlush(d);
        proposerOffres(d.getVehiculeId());
        return reponse(d);
    }

    /** Le client quitte la file (s'il avait une offre, elle passe au suivant). */
    public DemandeAttenteResponse annuler(Long id) {
        DemandeAttente d = trouver(id);
        if (!STATUTS_ACTIFS.contains(d.getStatut())) {
            throw new ConflictException("La demande " + id + " est déjà " + d.getStatut());
        }
        boolean avaitUneOffre = d.getStatut() == StatutDemandeAttente.OFFRE_ENVOYEE;
        d.setStatut(StatutDemandeAttente.ANNULEE);
        demandeRepository.saveAndFlush(d);
        if (avaitUneOffre) {
            proposerOffres(d.getVehiculeId());
        }
        return reponse(d);
    }

    // ---------- Automatique ----------

    /**
     * Réaction immédiate à une annulation / expiration / suppression de réservation.
     * Appelé après la validation en base, dans sa propre transaction : une erreur ici
     * n'empêche jamais l'annulation elle-même. Le try/catch entoure la transaction (et non l'inverse) :
     * une erreur annule proprement le traitement au lieu de faire échouer la requête HTTP déjà validée.
     */
    @EventListener
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void surVehiculeLibere(VehiculeLibereEvent evenement) {
        try {
            transactionSeparee.executeWithoutResult(s -> proposerOffres(evenement.vehiculeId()));
        } catch (RuntimeException e) {
            log.warn("Liste d'attente du véhicule {} non traitée ({}), reprise au prochain passage planifié",
                    evenement.vehiculeId(), e.toString());
        }
    }

    /**
     * Toutes les 5 minutes : offres sans réponse → EXPIREE (et passage au suivant), demandes dont la
     * date de début est passée → EXPIREE, puis envoi des offres pour toutes les files (filet de sécurité
     * pour les places libérées autrement, ex. modification de dates).
     */
    @Scheduled(cron = "0 */5 * * * *")
    public TraitementAttenteResponse traiter() {
        LocalDateTime maintenant = LocalDateTime.now();
        List<DemandeAttente> offresExpirees = demandeRepository
                .findByStatutAndOffreExpireABefore(StatutDemandeAttente.OFFRE_ENVOYEE, maintenant);
        offresExpirees.forEach(d -> d.setStatut(StatutDemandeAttente.EXPIREE));

        List<DemandeAttente> demandesPassees = demandeRepository
                .findByStatutInAndDateDebutBefore(STATUTS_ACTIFS, LocalDate.now());
        demandesPassees.forEach(d -> d.setStatut(StatutDemandeAttente.EXPIREE));
        demandeRepository.flush();

        int offres = 0;
        for (Long vehiculeId : demandeRepository.vehiculesAvecStatut(StatutDemandeAttente.EN_ATTENTE)) {
            offres += proposerOffres(vehiculeId);
        }
        if (!offresExpirees.isEmpty() || !demandesPassees.isEmpty() || offres > 0) {
            log.info("Liste d'attente : {} offre(s) expirée(s), {} demande(s) périmée(s), {} offre(s) envoyée(s)",
                    offresExpirees.size(), demandesPassees.size(), offres);
        }
        return new TraitementAttenteResponse(offresExpirees.size(), demandesPassees.size(), offres);
    }

    /**
     * Parcourt la file du véhicule dans l'ordre d'arrivée : chaque demande dont la période est devenue
     * libre reçoit une offre. Une offre bloque sa période, donc deux clients ne reçoivent jamais
     * la même place ; un client dont la période est encore prise garde sa position.
     *
     * @return nombre d'offres envoyées
     */
    int proposerOffres(Long vehiculeId) {
        verrouVehicule.verrouiller(vehiculeId);   // pas de réservation directe pendant qu'on attribue la place
        List<DemandeAttente> file = demandeRepository
                .findByVehiculeIdAndStatutOrderByDateInscriptionAscIdDemandeAsc(vehiculeId, StatutDemandeAttente.EN_ATTENTE);
        int envoyees = 0;
        for (DemandeAttente d : file) {
            if (d.getDateDebut().isBefore(LocalDate.now()) || !estLibre(vehiculeId, d.getDateDebut(), d.getDateFin())) {
                continue;
            }
            LocalDateTime maintenant = LocalDateTime.now();
            d.setStatut(StatutDemandeAttente.OFFRE_ENVOYEE);
            d.setDateOffre(maintenant);
            d.setOffreExpireA(maintenant.plusMinutes(props.dureeOffreMinutes()));
            demandeRepository.saveAndFlush(d); // la période est bloquée pour les demandes suivantes
            AttenteOffreEvenement evenement = new AttenteOffreEvenement(RabbitMQConfig.ATTENTE_OFFRE,
                    d.getIdDemande(), d.getClientId(), vehiculeId, d.getDateDebut(), d.getDateFin(),
                    d.getOffreExpireA(), maintenant);
            ApresCommit.executer(() -> reservationProducer.publierOffreAttente(evenement));
            log.info("Offre envoyée au client {} (demande {}) pour le véhicule {}, valable jusqu'à {}",
                    d.getClientId(), d.getIdDemande(), vehiculeId, d.getOffreExpireA());
            envoyees++;
        }
        return envoyees;
    }

    // ---------- Helpers ----------

    /** Ni réservation, ni offre en cours sur la période. */
    private boolean estLibre(Long vehiculeId, LocalDate debut, LocalDate fin) {
        return !reservationRepository.existsChevauchement(vehiculeId, debut, fin, STATUTS_BLOQUANTS, null)
                && !demandeRepository.existsOffreActive(vehiculeId, debut, fin, LocalDateTime.now());
    }

    private Integer position(DemandeAttente d) {
        if (d.getStatut() != StatutDemandeAttente.EN_ATTENTE) {
            return null;
        }
        List<DemandeAttente> file = demandeRepository
                .findByVehiculeIdAndStatutOrderByDateInscriptionAscIdDemandeAsc(d.getVehiculeId(), StatutDemandeAttente.EN_ATTENTE);
        for (int i = 0; i < file.size(); i++) {
            if (file.get(i).getIdDemande().equals(d.getIdDemande())) {
                return i + 1;
            }
        }
        return null;
    }

    private DemandeAttenteResponse reponse(DemandeAttente d) {
        return DemandeAttenteResponse.from(d, position(d));
    }

    private DemandeAttente trouver(Long id) {
        return demandeRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Demande de liste d'attente introuvable : " + id));
    }
}
