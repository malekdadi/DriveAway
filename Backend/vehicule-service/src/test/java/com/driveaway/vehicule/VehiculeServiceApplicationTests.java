package com.driveaway.vehicule;

import com.driveaway.vehicule.dto.VehiculeRequest;
import com.driveaway.vehicule.dto.VehiculeResponse;
import com.driveaway.vehicule.health.VehiculeFleetHealthIndicator;
import com.driveaway.vehicule.repository.CategorieRepository;
import com.driveaway.vehicule.service.VehiculeService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.Status;
import org.springframework.boot.test.context.SpringBootTest;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = {
        "eureka.client.enabled=false",
        "spring.rabbitmq.listener.simple.auto-startup=false",
        "spring.rabbitmq.listener.direct.auto-startup=false"
})
class VehiculeServiceApplicationTests {

    @Autowired
    private VehiculeFleetHealthIndicator fleetHealthIndicator;

    @Autowired
    private VehiculeService vehiculeService;

    @Autowired
    private CategorieRepository categorieRepository;

    @Test
    void contextLoads() {
        assertNotNull(fleetHealthIndicator);
        assertNotNull(vehiculeService);
    }

    @Test
    void customHealthIndicatorReportsUpWithFleetMetrics() {
        Health health = fleetHealthIndicator.health();
        assertEquals(Status.UP, health.getStatus());
        assertTrue(health.getDetails().containsKey("totalVehicules"));
        assertTrue(health.getDetails().containsKey("vehiculesDisponibles"));
        assertTrue(health.getDetails().containsKey("uploadsStorageReady"));
    }

    @Test
    void createVehiculeSucceedsEvenWithoutRunningRabbitBroker() {
        Long catId = categorieRepository.findAll().stream()
                .findFirst()
                .orElseThrow()
                .getIdCategorie();

        VehiculeResponse created = vehiculeService.create(new VehiculeRequest(
                "TU-TEST-99",
                "Renault",
                "Megane",
                2024,
                1000,
                "DISPONIBLE",
                catId
        ));

        assertNotNull(created.idVehicule());
        assertEquals("TU-TEST-99", created.immatriculation());
    }
}
