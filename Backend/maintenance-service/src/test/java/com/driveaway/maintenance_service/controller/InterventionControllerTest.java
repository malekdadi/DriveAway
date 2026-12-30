package com.driveaway.maintenance_service.controller;

import com.driveaway.maintenance_service.client.ReservationClient;
import com.driveaway.maintenance_service.client.VehiculeClient;
import com.driveaway.maintenance_service.domain.Intervention;
import com.driveaway.maintenance_service.domain.StatutIntervention;
import com.driveaway.maintenance_service.domain.TypeIntervention;
import com.driveaway.maintenance_service.dto.InterventionRequestDTO;
import com.driveaway.maintenance_service.dto.VehiculeDTO;
import com.driveaway.maintenance_service.producer.MaintenanceProducer;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "app.security.enabled=false"
)
class InterventionControllerTest {

    @Autowired
    private TestRestTemplate restTemplate;

    // Mocks nécessaires pour éviter BeanCreationException au démarrage
    @MockBean private MaintenanceProducer maintenanceProducer;
    @MockBean private RabbitTemplate      rabbitTemplate;
    @MockBean private VehiculeClient      vehiculeClient;
    @MockBean private ReservationClient   reservationClient;

    @Test
    void creerEtRecupererIntervention_retourne201Puis200() {
        when(vehiculeClient.getVehiculeById(99L))
                .thenReturn(new VehiculeDTO(99L, "Peugeot", "208", "123-TUN-456", 20000, "DISPONIBLE", null));

        InterventionRequestDTO request = new InterventionRequestDTO();
        request.setVehiculeId(99L);
        request.setType(TypeIntervention.VIDANGE);
        request.setStatut(StatutIntervention.PLANIFIEE);
        request.setKilometrage(20000);
        request.setCoutTotal(120.0);
        request.setGarageNom("Garage Test");

        ResponseEntity<Intervention> postResponse = restTemplate.postForEntity(
                "/api/maintenance/interventions",
                request,
                Intervention.class
        );

        assertThat(postResponse.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(postResponse.getBody()).isNotNull();
        Long createdId = postResponse.getBody().getId();
        assertThat(createdId).isNotNull();

        ResponseEntity<Intervention> getResponse = restTemplate.getForEntity(
                "/api/maintenance/interventions/" + createdId,
                Intervention.class
        );

        assertThat(getResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(getResponse.getBody()).isNotNull();
        assertThat(getResponse.getBody().getVehiculeId()).isEqualTo(99L);
    }

    @Test
    void getInterventionById_retourne404SiIntrouvable() {
        ResponseEntity<String> response = restTemplate.getForEntity(
                "/api/maintenance/interventions/999999",
                String.class
        );

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }
}
