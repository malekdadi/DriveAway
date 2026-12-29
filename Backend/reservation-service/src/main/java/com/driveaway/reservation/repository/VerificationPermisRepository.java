package com.driveaway.reservation.repository;

import com.driveaway.reservation.model.StatutVerificationPermis;
import com.driveaway.reservation.model.VerificationPermis;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface VerificationPermisRepository extends JpaRepository<VerificationPermis, Long> {

    List<VerificationPermis> findByReservationIdOrderByDateVerificationDescIdVerificationDesc(Long reservationId);

    boolean existsByReservationIdAndConducteurIsNullAndStatut(Long reservationId, StatutVerificationPermis statut);
}
