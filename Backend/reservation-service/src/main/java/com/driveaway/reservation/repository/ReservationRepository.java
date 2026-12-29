package com.driveaway.reservation.repository;

import com.driveaway.reservation.model.MotifAnnulation;
import com.driveaway.reservation.model.Reservation;
import com.driveaway.reservation.model.StatutReservation;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ReservationRepository extends JpaRepository<Reservation, Long> {

    /** Prochaine réservation active d'un véhicule qui n'est pas encore terminée à la date donnée. */
    Optional<Reservation> findFirstByVehiculeIdAndStatutInAndDateFinGreaterThanEqualOrderByDateDebutAsc(
            Long vehiculeId, Collection<StatutReservation> statuts, LocalDate date);

    /** Historique complet des réservations d'un client (plus récentes en premier). */
    List<Reservation> findByClientIdOrderByDateReservationDesc(Long clientId);

    /** Réservations d'un client filtrées sur une liste de statuts (ex. EN_ATTENTE, CONFIRMEE). */
    List<Reservation> findByClientIdAndStatutIn(Long clientId,
                                                Collection<StatutReservation> statuts,
                                                Sort sort);

    /** Réservations dans un statut donné créées avant une date limite (ex. EN_ATTENTE depuis plus de 24 h). */
    List<Reservation> findByStatutAndDateReservationBefore(StatutReservation statut, LocalDateTime limite);

    /** Réservations dans les statuts donnés qui finissent à partir d'une date (position des véhicules). */
    List<Reservation> findByStatutInAndDateFinGreaterThanEqual(Collection<StatutReservation> statuts, LocalDate date);

    /** Réservations dans un statut donné qui commencent à une date précise (rappel la veille du départ). */
    List<Reservation> findByStatutAndDateDebut(StatutReservation statut, LocalDate dateDebut);

    /** Réservations à venir sur des véhicules donnés (contrôle automatique du surclassement). */
    List<Reservation> findByStatutInAndVehiculeIdInAndDateDebutBetween(Collection<StatutReservation> statuts,
                                                                       Collection<Long> vehiculeIds,
                                                                       LocalDate debut, LocalDate fin);

    /** Réservations actives du véhicule qui chevauchent la période [debut, fin]. */
    @Query("""
            SELECT COUNT(r) > 0 FROM Reservation r
            WHERE r.vehiculeId = :vehiculeId
              AND r.statut IN :statuts
              AND r.dateDebut <= :fin
              AND r.dateFin >= :debut
              AND (:excludeId IS NULL OR r.idReservation <> :excludeId)
            """)
    boolean existsChevauchement(@Param("vehiculeId") Long vehiculeId,
                                @Param("debut") LocalDate debut,
                                @Param("fin") LocalDate fin,
                                @Param("statuts") Collection<StatutReservation> statuts,
                                @Param("excludeId") Long excludeId);

    // ---------- Statistiques ----------

    /** Réservations dans les statuts donnés qui chevauchent [debut, fin] (taux d'occupation). */
    @Query("""
            SELECT r FROM Reservation r
            WHERE r.statut IN :statuts
              AND r.dateDebut <= :fin
              AND r.dateFin >= :debut
            """)
    List<Reservation> findChevauchantPeriode(@Param("statuts") Collection<StatutReservation> statuts,
                                             @Param("debut") LocalDate debut,
                                             @Param("fin") LocalDate fin);

    /** Nombre de réservations créées dans [debut, finExclue[. */
    long countByDateReservationGreaterThanEqualAndDateReservationLessThan(LocalDateTime debut,
                                                                          LocalDateTime finExclue);

    /** Annulations des réservations créées dans [debut, finExclue[, regroupées par motif. */
    @Query("""
            SELECT r.motifAnnulation AS motif, COUNT(r) AS nombre,
                   COALESCE(SUM(r.fraisAnnulation), 0) AS frais
            FROM Reservation r
            WHERE r.statut = com.driveaway.reservation.model.StatutReservation.ANNULEE
              AND r.dateReservation >= :debut
              AND r.dateReservation < :finExclue
            GROUP BY r.motifAnnulation
            """)
    List<AnnulationsParMotif> compterAnnulationsParMotif(@Param("debut") LocalDateTime debut,
                                                         @Param("finExclue") LocalDateTime finExclue);

    /** Projection : une ligne par motif d'annulation (motif null = annulation antérieure au suivi du motif). */
    interface AnnulationsParMotif {
        MotifAnnulation getMotif();

        Long getNombre();

        BigDecimal getFrais();
    }

    /** Recherche multi-critères (tous les paramètres sont optionnels). */
    @Query("""
            SELECT r FROM Reservation r
            WHERE (:clientId IS NULL OR r.clientId = :clientId)
              AND (:vehiculeId IS NULL OR r.vehiculeId = :vehiculeId)
              AND (:statut IS NULL OR r.statut = :statut)
              AND (:dateDebut IS NULL OR r.dateFin >= :dateDebut)
              AND (:dateFin IS NULL OR r.dateDebut <= :dateFin)
            """)
    Page<Reservation> rechercher(@Param("clientId") Long clientId,
                                 @Param("vehiculeId") Long vehiculeId,
                                 @Param("statut") StatutReservation statut,
                                 @Param("dateDebut") LocalDate dateDebut,
                                 @Param("dateFin") LocalDate dateFin,
                                 Pageable pageable);
}