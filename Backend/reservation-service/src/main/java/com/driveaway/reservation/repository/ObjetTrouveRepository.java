package com.driveaway.reservation.repository;

import com.driveaway.reservation.model.ObjetTrouve;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ObjetTrouveRepository extends JpaRepository<ObjetTrouve, Long> {

    List<ObjetTrouve> findByVehiculeIdAndDateRemiseIsNull(Long vehiculeId);

    List<ObjetTrouve> findAllByOrderByIdObjetTrouveDesc();
}
