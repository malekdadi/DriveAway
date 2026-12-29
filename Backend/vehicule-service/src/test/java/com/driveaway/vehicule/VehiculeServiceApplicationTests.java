package com.driveaway.vehicule;

import com.driveaway.vehicule.consumer.VehiculeConsumer;
import com.driveaway.vehicule.dto.CategorieRequest;
import com.driveaway.vehicule.dto.CategorieResponse;
import com.driveaway.vehicule.dto.VehiculeRequest;
import com.driveaway.vehicule.dto.VehiculeResponse;
import com.driveaway.vehicule.health.VehiculeFleetHealthIndicator;
import com.driveaway.vehicule.repository.CategorieRepository;
import com.driveaway.vehicule.service.CategorieService;
import com.driveaway.vehicule.service.VehiculeService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.Status;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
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
    private CategorieService categorieService;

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

    @Test
    void filtersAndSortsVehiculesAndCategoriesAcrossAttributes() throws Exception {
        Long catId = categorieRepository.findAll().stream()
                .findFirst()
                .orElseThrow()
                .getIdCategorie();

        VehiculeResponse created = vehiculeService.create(new VehiculeRequest(
                "TU-FILT-77",
                "Audi",
                "A4",
                2025,
                4200,
                "DISPONIBLE",
                catId,
                320
        ));
        try {
            mockMvc.perform(get("/api/vehicules")
                            .param("q", "TU-FILT-77")
                            .param("marque", "Audi")
                            .param("anneeMin", "2024")
                            .param("anneeMax", "2026")
                            .param("kmMax", "5000")
                            .param("prixMax", "350")
                            .param("statut", "DISPONIBLE")
                            .param("idCategorie", String.valueOf(catId))
                            .param("sortBy", "prixJournalier")
                            .param("direction", "desc"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.length()").value(1))
                    .andExpect(jsonPath("$[0].immatriculation").value("TU-FILT-77"))
                    .andExpect(jsonPath("$[0].prixJournalier").value(320));

            mockMvc.perform(get("/api/vehicules")
                            .param("sortBy", "marque")
                            .param("direction", "asc"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[0].marque").value(notNullValue()));

            mockMvc.perform(get("/api/categories")
                            .param("statut", "true")
                            .param("sortBy", "nombreVehicules")
                            .param("direction", "desc"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[0].idCategorie").value(notNullValue()));
        } finally {
            vehiculeService.delete(created.idVehicule());
        }
    }

    @Test
    void uploadAndDeleteImagesEnforceAdminAndDeleteCategoryRejectsNonEmpty() throws Exception {
        var clientJwt = SecurityMockMvcRequestPostProcessors.jwt()
                .authorities(new SimpleGrantedAuthority("ROLE_CLIENT"));
        var adminJwt = SecurityMockMvcRequestPostProcessors.jwt()
                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));

        CategorieResponse cat = categorieService.create(new CategorieRequest(
                "TestCatImages",
                "Catégorie temporaire pour tests",
                true
        ));
        VehiculeResponse car = vehiculeService.create(new VehiculeRequest(
                "TU-IMG-88",
                "Peugeot",
                "3008",
                2024,
                8000,
                "DISPONIBLE",
                cat.idCategorie(),
                260
        ));

        try {
            byte[] pngStub = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A};
            MockMultipartFile carImg = new MockMultipartFile("files", "car.png", "image/png", pngStub);
            MockMultipartFile catImg = new MockMultipartFile("file", "cat.png", "image/png", pngStub);

            mockMvc.perform(multipart("/api/vehicules/{id}/images", car.idVehicule()).file(carImg))
                    .andExpect(status().isUnauthorized());

            mockMvc.perform(multipart("/api/vehicules/{id}/images", car.idVehicule()).file(carImg).with(clientJwt))
                    .andExpect(status().isForbidden());

            String body = mockMvc.perform(multipart("/api/vehicules/{id}/images", car.idVehicule()).file(carImg).with(adminJwt))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.images.length()").value(1))
                    .andReturn().getResponse().getContentAsString();

            String uploadedUrl = com.fasterxml.jackson.databind.json.JsonMapper.builder().build()
                    .readTree(body).path("images").get(0).asText();

            mockMvc.perform(delete("/api/vehicules/{id}/images", car.idVehicule())
                            .param("url", uploadedUrl)
                            .with(adminJwt))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.images.length()").value(0));

            mockMvc.perform(multipart("/api/categories/{id}/image", cat.idCategorie()).file(catImg).with(clientJwt))
                    .andExpect(status().isForbidden());

            mockMvc.perform(multipart("/api/categories/{id}/image", cat.idCategorie()).file(catImg).with(adminJwt))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.imageUrl").value(startsWith("/uploads/")));

            mockMvc.perform(delete("/api/categories/{id}/image", cat.idCategorie()).with(adminJwt))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.imageUrl").value(nullValue()));

            mockMvc.perform(delete("/api/categories/{id}", cat.idCategorie()).with(adminJwt))
                    .andExpect(status().isConflict());
        } finally {
            vehiculeService.delete(car.idVehicule());
            mockMvc.perform(delete("/api/categories/{id}", cat.idCategorie()).with(adminJwt))
                    .andExpect(status().isNoContent());
        }
    }
}
