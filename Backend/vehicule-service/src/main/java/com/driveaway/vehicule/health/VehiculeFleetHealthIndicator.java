package com.driveaway.vehicule.health;

import com.driveaway.vehicule.repository.CategorieRepository;
import com.driveaway.vehicule.repository.VehiculeRepository;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.stereotype.Component;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Custom Spring Boot Actuator HealthIndicator (Atelier 2).
 * Verifies database repository reachability and local uploads directory readiness,
 * exposing live fleet counts under /actuator/health -> components.vehiculeFleet.
 */
@Component("vehiculeFleet")
public class VehiculeFleetHealthIndicator implements HealthIndicator {

    private final VehiculeRepository vehiculeRepository;
    private final CategorieRepository categorieRepository;

    public VehiculeFleetHealthIndicator(VehiculeRepository vehiculeRepository,
                                        CategorieRepository categorieRepository) {
        this.vehiculeRepository = vehiculeRepository;
        this.categorieRepository = categorieRepository;
    }

    @Override
    public Health health() {
        try {
            long totalVehicules = vehiculeRepository.count();
            long disponibles = vehiculeRepository.findByStatut("DISPONIBLE").size();
            long totalCategories = categorieRepository.count();
            boolean uploadsReady = Files.isWritable(Path.of("uploads")) || !Files.exists(Path.of("uploads"));

            return Health.up()
                    .withDetail("totalVehicules", totalVehicules)
                    .withDetail("vehiculesDisponibles", disponibles)
                    .withDetail("totalCategories", totalCategories)
                    .withDetail("uploadsStorageReady", uploadsReady)
                    .build();
        } catch (Exception ex) {
            return Health.down(ex)
                    .withDetail("error", "Impossible d'interroger le parc véhicules")
                    .build();
        }
    }
}
