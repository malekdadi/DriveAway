package com.driveaway.reservation.repository;

import com.driveaway.reservation.model.VerrouVehicule;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface VerrouVehiculeRepository extends JpaRepository<VerrouVehicule, Long> {

    /** Verrouille la ligne du véhicule jusqu'à la fin de la transaction en cours. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select v from VerrouVehicule v where v.vehiculeId = :vehiculeId")
    Optional<VerrouVehicule> verrouiller(@Param("vehiculeId") Long vehiculeId);
}
