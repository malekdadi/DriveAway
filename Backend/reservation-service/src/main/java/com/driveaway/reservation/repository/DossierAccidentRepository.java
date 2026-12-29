package com.driveaway.reservation.repository;

import com.driveaway.reservation.model.DossierAccident;
import com.driveaway.reservation.model.StatutAccident;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;

public interface DossierAccidentRepository extends JpaRepository<DossierAccident, Long> {

    List<DossierAccident> findByContratReservationIdReservationOrderByIdDossierDesc(Long reservationId);

    /** Blessés d'abord, puis les plus anciens. */
    @Query("""
            SELECT d FROM DossierAccident d JOIN FETCH d.contrat c JOIN FETCH c.reservation
            WHERE d.statut = :statut
            ORDER BY d.blesses DESC, d.idDossier ASC
            """)
    List<DossierAccident> lister(@Param("statut") StatutAccident statut);

    boolean existsByContratIdContratAndStatut(Long contratId, StatutAccident statut);

    boolean existsByContratIdContratAndDateAccidentAndStatut(Long contratId, LocalDate date, StatutAccident statut);
}
