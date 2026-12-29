package com.driveaway.reservation.repository;

import com.driveaway.reservation.model.ObjetPerdu;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface ObjetPerduRepository extends JpaRepository<ObjetPerdu, Long> {

    /** Objets toujours recherchés, les plus anciens d'abord. */
    @Query("""
            SELECT p FROM ObjetPerdu p JOIN FETCH p.contrat c JOIN FETCH c.reservation
            WHERE p.objetRendu IS NULL ORDER BY p.idObjetPerdu
            """)
    List<ObjetPerdu> recherches();

    List<ObjetPerdu> findByContratReservationIdReservationOrderByIdObjetPerduDesc(Long reservationId);
}
