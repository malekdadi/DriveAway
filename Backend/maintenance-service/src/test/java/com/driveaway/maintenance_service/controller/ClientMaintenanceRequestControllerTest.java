package com.driveaway.maintenance_service.controller;

import com.driveaway.maintenance_service.client.ReservationClient;
import com.driveaway.maintenance_service.client.VehiculeClient;
import com.driveaway.maintenance_service.dto.ClientMaintenanceRequestDTO;
import com.driveaway.maintenance_service.dto.ClientMaintenanceRequestResponseDTO;
import com.driveaway.maintenance_service.producer.MaintenanceProducer;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class ClientMaintenanceRequestControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockBean private MaintenanceProducer maintenanceProducer;
    @MockBean private RabbitTemplate rabbitTemplate;
    @MockBean private VehiculeClient vehiculeClient;
    @MockBean private ReservationClient reservationClient;

    @Test
    void createAndListRequests_persistsRequestForItsAuthenticatedClient() throws Exception {
        String clientId = UUID.randomUUID().toString();
        ClientMaintenanceRequestDTO request = new ClientMaintenanceRequestDTO(
                "Peugeot 208",
                "Entretien périodique",
                "Sfax",
                LocalDateTime.of(2026, 12, 30, 10, 0),
                "Vidange"
        );

        String postBody = mockMvc.perform(post("/api/maintenance/client-requests")
                        .with(jwt().jwt(token -> token.subject(clientId))
                                .authorities(new SimpleGrantedAuthority("ROLE_CLIENT")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        ClientMaintenanceRequestResponseDTO savedRequest =
                objectMapper.readValue(postBody, ClientMaintenanceRequestResponseDTO.class);

        assertThat(savedRequest.id()).isNotNull();

        String listBody = mockMvc.perform(get("/api/maintenance/client-requests")
                        .with(jwt().jwt(token -> token.subject(clientId))
                                .authorities(new SimpleGrantedAuthority("ROLE_CLIENT"))))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        ClientMaintenanceRequestResponseDTO[] listResponse =
                objectMapper.readValue(listBody, ClientMaintenanceRequestResponseDTO[].class);

        assertThat(listResponse).hasSize(1);
        assertThat(listResponse[0].id()).isEqualTo(savedRequest.id());
        assertThat(listResponse[0].agency()).isEqualTo("Sfax");
        assertThat(listResponse[0].details()).isEqualTo("Vidange");

        String otherClientBody = mockMvc.perform(get("/api/maintenance/client-requests")
                        .with(jwt().jwt(token -> token.subject(UUID.randomUUID().toString()))
                                .authorities(new SimpleGrantedAuthority("ROLE_CLIENT"))))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        ClientMaintenanceRequestResponseDTO[] otherClientResponse =
                objectMapper.readValue(otherClientBody, ClientMaintenanceRequestResponseDTO[].class);
        assertThat(otherClientResponse).isEmpty();
    }

    @Test
    void clientRequests_rejectAnonymousAndAdminUsers() throws Exception {
        mockMvc.perform(get("/api/maintenance/client-requests"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/maintenance/client-requests")
                        .with(jwt().jwt(token -> token.subject("admin-user"))
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isForbidden());
    }
}
