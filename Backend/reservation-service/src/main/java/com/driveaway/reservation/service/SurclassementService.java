package com.driveaway.reservation.service;

import com.driveaway.reservation.client.VehiculeClient;
import com.driveaway.reservation.client.VehiculeDto;
import com.driveaway.reservation.config.RabbitMQConfig;
import com.driveaway.reservation.config.SurclassementProperties;
import com.driveaway.reservation.dto.SurclassementResponse;
import com.driveaway.reservation.dto.SurclassementResponse.TypeAttribution;
import com.driveaway.reservation.dto.SurclassementResponse.VehiculeResume;
import com.driveaway.reservation.exception.ConflictException;
import com.driveaway.reservation.exception.ResourceNotFoundException;
import com.driveaway.reservation.exception.ServiceIndisponibleException;
import com.driveaway.reservation.messaging.ReservationProducer;
import com.driveaway.reservation.messaging.SurclassementEvenement;
import com.driveaway.reservation.model.MotifSurclassement;
import com.driveaway.reservation.model.Contrat;
import com.driveaway.reservation.model.Reservation;
import com.driveaway.reservation.model.StatutReservation;
import com.driveaway.reservation.repository.ContratRepository;
import com.driveaway.reservation.repository.DemandeAttenteRepository;
import com.driveaway.reservation.repository.ReservationRepository;
import com.driveaway.reservation.repository.VerrouVehiculeRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * Surclassement automatique : quand le véhicule réservé n'est plus disponible (panne, retard du client
 * précédent...), la réservation reçoit un autre véhicule <b>au même prix</b>.
 * <p>
 * Ordre de préférence :
 * <ol>
 *   <li>un véhicule de la <b>même catégorie</b> (remplacement équivalent) ;</li>
 *   <li>sinon la catégorie <b>immédiatement supérieure</b>, puis la suivante... (surclassement) ;</li>
 *   <li>à catégorie égale, le véhicule le moins kilométré.</li>
 * </ol>
 * Un candidat est écarté s'il est en maintenance / hors service, s'il est déjà réservé sur la période,
 * ou s'il est encore loué alors que le départ est aujourd'hui ou demain.
 */
@Service
@Transactional(isolation = Isolation.READ_COMMITTED)   // voir VerrouVehiculeRepository
public class SurclassementService {

    private static final Logger log = LoggerFactory.getLogger(SurclassementService.class);

    private static final Set<StatutReservation> STATUTS_BLOQUANTS =
            EnumSet.of(StatutReservation.EN_ATTENTE, StatutReservation.CONFIRMEE);
    private static final String STATUT_LOUE = "LOUE";

    private final ReservationRepository reservationRepository;
    private final ContratRepository contratRepository;
    private final DemandeAttenteRepository demandeAttenteRepository;
    private final VehiculeClient vehiculeClient;
    private final ReservationProducer reservationProducer;
    private final SurclassementProperties props;
    private final VerrouVehiculeRepository verrouVehiculeRepository;

    public SurclassementService(ReservationRepository reservationRepository, ContratRepository contratRepository,
                                DemandeAttenteRepository demandeAttenteRepository,
                                VehiculeClient vehiculeClient, ReservationProducer reservationProducer,
                                SurclassementProperties props,
                                VerrouVehiculeRepository verrouVehiculeRepository) {
        this.reservationRepository = reservationRepository;
        this.contratRepository = contratRepository;
        this.demandeAttenteRepository = demandeAttenteRepository;
        this.vehiculeClient = vehiculeClient;
        this.reservationProducer = reservationProducer;
        this.props = props;
        this.verrouVehiculeRepository = verrouVehiculeRepository;
    }

    /** Remplace le véhicule d'une réservation (appelé par un agent ou par maintenance-service). */
    public SurclassementResponse surclasser(Long reservationId, MotifSurclassement motif) {
        Reservation r = reservationRepository.findById(reservationId)
                .orElseThrow(() -> new ResourceNotFoundException("Réservation introuvable : " + reservationId));
        verifierSurclassable(r);
        List<VehiculeDto> flotte = flotte();
        VehiculeDto actuel = flotte.stream()
                .filter(v -> r.getVehiculeId().equals(v.idVehicule()))
                .findFirst()
                .orElseThrow(() -> new ConflictException(
                        "Le véhicule " + r.getVehiculeId() + " est inconnu de vehicule-service"));
        return appliquer(r, actuel, flotte, motif == null ? MotifSurclassement.AUTRE : motif);
    }

    /**
     * Contrôle automatique (toutes les heures, à la demie) : les réservations qui commencent dans les
     * prochains jours et dont le véhicule est en maintenance / hors service sont réaffectées.
     *
     * @return nombre de réservations réaffectées
     */
    @Scheduled(cron = "0 30 * * * *")
    public int controlerVehiculesIndisponibles() {
        List<VehiculeDto> flotte = vehiculeClient.listerVehicules();
        if (flotte == null) {
            log.warn("Contrôle des surclassements ignoré : vehicule-service indisponible");
            return 0;
        }
        Set<Long> indisponibles = flotte.stream()
                .filter(v -> props.estIndisponible(v.statut()))
                .map(VehiculeDto::idVehicule)
                .collect(Collectors.toSet());
        if (indisponibles.isEmpty()) {
            return 0;
        }
        LocalDate aujourdhui = LocalDate.now();
        List<Reservation> impactees = reservationRepository.findByStatutInAndVehiculeIdInAndDateDebutBetween(
                STATUTS_BLOQUANTS, indisponibles, aujourdhui, aujourdhui.plusDays(props.horizonJours()));

        int reaffectees = 0;
        for (Reservation r : impactees) {
            if (contratSigne(r)) {
                continue; // contrat déjà signé : c'est à l'agent de décider
            }
            VehiculeDto actuel = flotte.stream()
                    .filter(v -> r.getVehiculeId().equals(v.idVehicule())).findFirst().orElseThrow();
            try {
                appliquer(r, actuel, flotte, MotifSurclassement.CONTROLE_AUTOMATIQUE);
                reaffectees++;
            } catch (ConflictException e) {
                log.warn("Réservation {} : véhicule {} indisponible et aucun remplaçant trouvé ({})",
                        r.getIdReservation(), r.getVehiculeId(), e.getMessage());
            }
        }
        if (reaffectees > 0) {
            log.info("Contrôle des surclassements : {} réservation(s) réaffectée(s)", reaffectees);
        }
        return reaffectees;
    }

    /**
     * Choisit le meilleur remplaçant (fonction pure, testée sans Spring).
     *
     * @param libreSurLaPeriode vrai si le véhicule n'a aucune réservation qui chevauche la période
     * @param departImminent    vrai si le départ est aujourd'hui ou demain : un véhicule encore LOUE est écarté
     */
    static Optional<VehiculeDto> choisirRemplacant(VehiculeDto actuel, List<VehiculeDto> flotte,
                                                   SurclassementProperties props,
                                                   Predicate<VehiculeDto> libreSurLaPeriode,
                                                   boolean departImminent) {
        return remplacants(actuel, flotte, props, libreSurLaPeriode, departImminent).stream().findFirst();
    }

    /** Tous les remplaçants possibles, le meilleur d'abord (aussi proposés aux clients en liste d'attente). */
    static List<VehiculeDto> remplacants(VehiculeDto actuel, List<VehiculeDto> flotte,
                                         SurclassementProperties props, Predicate<VehiculeDto> libreSurLaPeriode,
                                         boolean departImminent) {
        int rangActuel = props.rang(actuel.nomCategorie());
        // Catégorie hors classement (ex. Utilitaire) : seulement la même catégorie
        Predicate<VehiculeDto> semblable = v -> rangActuel >= 0 ? props.rang(v.nomCategorie()) >= rangActuel
                : actuel.nomCategorie() != null && actuel.nomCategorie().equalsIgnoreCase(v.nomCategorie());
        return flotte.stream()
                .filter(v -> v.idVehicule() != null && !v.idVehicule().equals(actuel.idVehicule()))
                .filter(semblable)
                .filter(v -> !props.estIndisponible(v.statut()))
                .filter(v -> !(departImminent && STATUT_LOUE.equalsIgnoreCase(v.statut())))
                .filter(libreSurLaPeriode)
                .sorted(Comparator.<VehiculeDto>comparingInt(v -> props.rang(v.nomCategorie()))
                        .thenComparing(VehiculeDto::kilometrage, Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(VehiculeDto::idVehicule))
                .toList();
    }

    private SurclassementResponse appliquer(Reservation r, VehiculeDto actuel, List<VehiculeDto> flotte,
                                            MotifSurclassement motif) {
        int rangActuel = props.rang(actuel.nomCategorie());
        if (rangActuel < 0) {
            throw new ConflictException("La catégorie '" + actuel.nomCategorie() + "' du véhicule "
                    + actuel.idVehicule() + " ne fait pas partie des catégories surclassables " + props.ordreCategories());
        }
        boolean departImminent = !r.getDateDebut().isAfter(LocalDate.now().plusDays(1));
        // Libre = aucune réservation ET aucune offre de liste d'attente en cours sur la période
        Predicate<VehiculeDto> libre = v -> !reservationRepository.existsChevauchement(
                v.idVehicule(), r.getDateDebut(), r.getDateFin(), STATUTS_BLOQUANTS, r.getIdReservation())
                // Une voiture proposée à un client de la liste d'attente lui est réservée
                && !demandeAttenteRepository.existsOffreActive(
                v.idVehicule(), r.getDateDebut(), r.getDateFin(), LocalDateTime.now());

        VehiculeDto nouveau = choisirRemplacant(actuel, flotte, props, libre, departImminent)
                .orElseThrow(() -> new ConflictException("Aucun véhicule de catégorie " + actuel.nomCategorie()
                        + " ou supérieure n'est disponible du " + r.getDateDebut() + " au " + r.getDateFin()));
        // Verrou puis nouvelle vérification : une réservation concurrente a pu prendre ce véhicule entre-temps
        verrouVehiculeRepository.verrouiller(nouveau.idVehicule());
        if (!libre.test(nouveau)) {
            throw new ConflictException("Le véhicule " + nouveau.idVehicule()
                    + " vient d'être réservé par une autre demande : relancez le surclassement");
        }

        TypeAttribution type = props.rang(nouveau.nomCategorie()) > rangActuel
                ? TypeAttribution.SURCLASSEMENT : TypeAttribution.EQUIVALENT;
        if (r.getVehiculeIdInitial() == null) {
            r.setVehiculeIdInitial(actuel.idVehicule());
        }
        r.setVehiculeId(nouveau.idVehicule());
        r.setDateSurclassement(LocalDateTime.now());
        contratRepository.findByReservationIdReservation(r.getIdReservation())
                .ifPresent(Contrat::annulerCodeSignature);
        reservationRepository.save(r);

        // Après le commit seulement : aucun message si la transaction échoue ensuite
        SurclassementEvenement evenement = new SurclassementEvenement(RabbitMQConfig.RESERVATION_SURCLASSEE,
                r.getIdReservation(), r.getClientId(), type, motif, actuel.idVehicule(), actuel.nomCategorie(),
                nouveau.idVehicule(), nouveau.nomCategorie(), r.getDateDebut(), r.getDateFin(),
                r.getMontantEstime(), LocalDateTime.now());
        ApresCommit.executer(() -> reservationProducer.publierSurclassement(evenement));
        log.info("Réservation {} : véhicule {} ({}) remplacé par {} ({}) - {} / {}", r.getIdReservation(),
                actuel.idVehicule(), actuel.nomCategorie(), nouveau.idVehicule(), nouveau.nomCategorie(), type, motif);

        String message = type == TypeAttribution.SURCLASSEMENT
                ? "Surclassement offert : " + actuel.nomCategorie() + " → " + nouveau.nomCategorie() + ", au même prix"
                : "Véhicule remplacé par un modèle équivalent (" + nouveau.nomCategorie() + "), au même prix";
        return new SurclassementResponse(r.getIdReservation(), type, motif, VehiculeResume.de(actuel),
                VehiculeResume.de(nouveau), r.getPrixJournalier(), r.getMontantEstime(), message);
    }

    private void verifierSurclassable(Reservation r) {
        if (!STATUTS_BLOQUANTS.contains(r.getStatut())) {
            throw new ConflictException("Seule une réservation EN_ATTENTE ou CONFIRMEE peut changer de véhicule (statut : "
                    + r.getStatut() + ")");
        }
        if (contratSigne(r)) {
            throw new ConflictException("Le contrat est déjà signé pour la réservation " + r.getIdReservation()
                    + " : le véhicule ne peut plus être changé");
        }
    }

    /** Un contrat non signé ne bloque pas : il lit le véhicule dans la réservation. */
    private boolean contratSigne(Reservation r) {
        return contratRepository.findByReservationIdReservation(r.getIdReservation())
                .map(Contrat::estSigne).orElse(false);
    }

    private List<VehiculeDto> flotte() {
        List<VehiculeDto> flotte = vehiculeClient.listerVehicules();
        if (flotte == null) {
            throw new ServiceIndisponibleException("vehicule-service est indisponible : surclassement impossible pour le moment");
        }
        return flotte;
    }
}
