package com.driveaway.reservation.repository;

import com.driveaway.reservation.model.Amende;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface AmendeRepository extends JpaRepository<Amende, Long> {

    Optional<Amende> findByClePv(String clePv);

    @Query("""
            SELECT a FROM Amende a LEFT JOIN FETCH a.contrat c LEFT JOIN FETCH c.reservation
            ORDER BY a.idAmende DESC
            """)
    List<Amende> lister();

    List<Amende> findByContratReservationIdReservationOrderByIdAmendeDesc(Long reservationId);
}
