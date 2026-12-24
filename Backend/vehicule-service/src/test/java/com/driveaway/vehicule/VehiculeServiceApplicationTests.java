package com.driveaway.vehicule;

import com.driveaway.vehicule.consumer.VehiculeConsumer;
import com.driveaway.vehicule.dto.VehiculeRequest;
import com.driveaway.vehicule.dto.VehiculeResponse;
import com.driveaway.vehicule.health.VehiculeFleetHealthIndicator;
import com.driveaway.vehicule.repository.CategorieRepository;
import com.driveaway.vehicule.service.VehiculeService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.Status;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.web.servlet.MockMvc;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "eureka.client.enabled=false",
        "spring.rabbitmq.listener.simple.auto-startup=false",
        "spring.rabbitmq.listener.direct.auto-startup=false"
})
@AutoConfigureMockMvc
class VehiculeServiceApplicationTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private VehiculeFleetHealthIndicator fleetHealthIndicator;

    @Autowired
    private VehiculeService vehiculeService;

    @Autowired
    private CategorieRepository categorieRepository;

    @Autowired
    private VehiculeConsumer vehiculeConsumer;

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

    @Test
    void backofficeAndWritesEnforceAdminRoleWhileCatalogIsPublic() throws Exception {
        mockMvc.perform(get("/api/vehicules"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/vehicules")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/backoffice")
                        .with(SecurityMockMvcRequestPostProcessors.jwt()
                                .authorities(new SimpleGrantedAuthority("ROLE_CLIENT"))))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/vehicules")
                        .with(SecurityMockMvcRequestPostProcessors.jwt()
                                .authorities(new SimpleGrantedAuthority("ROLE_CLIENT")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/backoffice")
                        .with(SecurityMockMvcRequestPostProcessors.jwt()
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isOk());
    }

    @Test
    void rabbitConsumersSyncVehicleStatusAndKilometrage() {
        vehiculeConsumer.recevoirNotificationImmobilisation("IMMOBILISATION MANUELLE | Véhicule=1 | Motif=Freins");
        assertEquals("EN_MAINTENANCE", vehiculeService.findById(1L).statut());

        vehiculeConsumer.recevoirNotificationImmobilisation("REMISE EN SERVICE | Véhicule=1 | Immobilisation=1");
        assertEquals("DISPONIBLE", vehiculeService.findById(1L).statut());

        vehiculeConsumer.recevoirNotificationLocationTerminee("1:19850");
        VehiculeResponse updated = vehiculeService.findById(1L);
        assertEquals(19850, updated.kilometrage());
        assertEquals("DISPONIBLE", updated.statut());
    }
}
