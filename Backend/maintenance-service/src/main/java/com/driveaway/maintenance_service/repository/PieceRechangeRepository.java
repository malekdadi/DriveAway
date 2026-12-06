package com.driveaway.maintenance_service.repository;

import com.driveaway.maintenance_service.domain.PieceRechange;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface PieceRechangeRepository extends JpaRepository<PieceRechange, Long> {
    List<PieceRechange> findByInterventionId(Long interventionId);
}
