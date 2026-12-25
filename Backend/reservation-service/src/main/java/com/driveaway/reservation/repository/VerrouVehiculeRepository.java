package com.driveaway.reservation.repository;

import com.driveaway.reservation.model.VerrouVehicule;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

public interface VerrouVehiculeRepository extends Repository<VerrouVehicule, Long> {

    /** Crée la ligne du véhicule si besoin et la verrouille jusqu'à la fin de la transaction. */
    @Modifying
    @Query(value = "INSERT INTO verrou_vehicule (vehicule_id) VALUES (:vehiculeId) "
            + "ON DUPLICATE KEY UPDATE vehicule_id = VALUES(vehicule_id)", nativeQuery = true)
    void verrouiller(@Param("vehiculeId") Long vehiculeId);
}
