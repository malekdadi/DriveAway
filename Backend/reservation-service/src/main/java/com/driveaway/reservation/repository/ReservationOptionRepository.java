package com.driveaway.reservation.repository;

import com.driveaway.reservation.model.ReservationOption;
import com.driveaway.reservation.model.StatutReservation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

public interface ReservationOptionRepository extends JpaRepository<ReservationOption, Long> {

    List<ReservationOption> findByReservationIdReservationOrderByIdReservationOptionAsc(Long reservationId);

    void deleteByReservationIdReservation(Long reservationId);

    /** Options déjà prises dans une agence (agence de retrait) sur des réservations qui chevauchent [debut, fin]. */
    @Query("""
            select ro from ReservationOption ro join fetch ro.reservation r
            where ro.option.idOption = :optionId
              and r.agenceRetraitId = :agenceId
              and r.statut in :statuts
              and r.dateDebut <= :fin and r.dateFin >= :debut
              and (:excludeId is null or r.idReservation <> :excludeId)
            """)
    List<ReservationOption> occupations(@Param("optionId") Long optionId,
                                        @Param("agenceId") Long agenceId,
                                        @Param("debut") LocalDate debut,
                                        @Param("fin") LocalDate fin,
                                        @Param("statuts") Collection<StatutReservation> statuts,
                                        @Param("excludeId") Long excludeId);
}
