package com.driveaway.reservation.repository;

import com.driveaway.reservation.model.RapportEtatLieux;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface RapportEtatLieuxRepository extends JpaRepository<RapportEtatLieux, Long> {

    Optional<RapportEtatLieux> findByContratId(Long contratId);
}
