package com.driveaway.agence;

import com.driveaway.agence.config.RabbitMQConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.actuate.observability.AutoConfigureObservability;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Verifies Keycloak OAuth2 Resource Server RBAC (401 without token, 403 for CLIENT, 200/201 for ADMIN)
 * and cross-service RabbitMQ notification publishing to notification.user (MongoDB notification-service).
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:agencedb_sec;DB_CLOSE_DELAY=-1",
        "eureka.client.enabled=false",
        "spring.cloud.discovery.enabled=false",
        "spring.rabbitmq.listener.simple.auto-startup=false",
        "spring.rabbitmq.listener.direct.auto-startup=false",
        "app.security.enabled=true",
        "app.gateway.fallback-url=",
        "app.tracking.osrm-url="
})
@AutoConfigureMockMvc
@AutoConfigureObservability
@Transactional
class AgenceSecurityIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private JwtDecoder jwtDecoder;

    @MockBean
    private RabbitTemplate rabbitTemplate;

    @BeforeEach
    void setUpTokens() {
        Jwt clientJwt = Jwt.withTokenValue("client-token")
                .header("alg", "RS256")
                .subject("client-user-id")
                .claim("preferred_username", "client")
                .claim("realm_access", Map.of("roles", List.of("CLIENT")))
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(3600))
                .build();

        Jwt adminJwt = Jwt.withTokenValue("admin-token")
                .header("alg", "RS256")
                .subject("admin-user-id")
                .claim("preferred_username", "admin")
                .claim("resource_access", Map.of("driveaway-gateway", Map.of("roles", List.of("admin"))))
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(3600))
                .build();

        when(jwtDecoder.decode("client-token")).thenReturn(clientJwt);
        when(jwtDecoder.decode("admin-token")).thenReturn(adminJwt);
    }

    @Test
    void shouldAllowPublicReadAndObservabilityEndpointsWithoutToken() throws Exception {
        mockMvc.perform(get("/api/agences"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/agences/1/ouverture"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/actuator/prometheus"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.components.securitySchemes.bearerAuth.type").value("http"));
    }

    @Test
    void shouldReturn401WithoutTokenAnd403ForClientOnAdminRoutes() throws Exception {
        String payload = """
                {
                  "nom": "Agence Securite Test",
                  "adresse": "10 Avenue Habib Bourguiba",
                  "ville": "Mahdia",
                  "telephone": "+216 73 690 100",
                  "heureOuverture": "08:00:00",
                  "heureFermeture": "18:00:00"
                }
                """;

        // 401 Unauthorized without Bearer token
        mockMvc.perform(post("/api/agences")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(delete("/api/agences/12"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/agence-backoffice"))
                .andExpect(status().isUnauthorized());

        // 403 Forbidden with valid CLIENT JWT
        mockMvc.perform(post("/api/agences")
                        .header("Authorization", "Bearer client-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/agences/2/statut")
                        .header("Authorization", "Bearer client-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"statut\":\"FERMEE_TEMPORAIREMENT\"}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(delete("/api/agences/12")
                        .header("Authorization", "Bearer client-token"))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/agence-backoffice")
                .header("Authorization", "Bearer client-token"))
                .andExpect(status().isForbidden());
    }

    @Test
    void shouldAllowAdminTokenAndPublishNotificationUserEvents() throws Exception {
        String payload = """
                {
                  "nom": "Mahdia Corniche",
                  "adresse": "Route de la Corniche, Mahdia",
                  "ville": "Mahdia",
                  "telephone": "+216 73 690 200",
                  "heureOuverture": "08:00:00",
                  "heureFermeture": "19:00:00",
                  "latitude": 35.5047,
                  "longitude": 11.0622
                }
                """;

        mockMvc.perform(post("/api/agences")
                        .header("Authorization", "Bearer admin-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.nom").value("Mahdia Corniche"));

        mockMvc.perform(patch("/api/agences/2/statut")
                        .header("Authorization", "Bearer admin-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"statut\":\"FERMEE_TEMPORAIREMENT\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("FERMEE_TEMPORAIREMENT"));

        mockMvc.perform(get("/agence-backoffice")
                        .header("Authorization", "Bearer admin-token"))
                .andExpect(status().isOk());

        ArgumentCaptor<String> agenceQueueCaptor = ArgumentCaptor.forClass(String.class);
        verify(rabbitTemplate, atLeastOnce()).convertAndSend(eq(RabbitMQConfig.AGENCE_QUEUE), agenceQueueCaptor.capture());
        assertThat(agenceQueueCaptor.getAllValues()).anyMatch(m -> m.startsWith("AGENCE_CREEE:"));

        ArgumentCaptor<String> notifQueueCaptor = ArgumentCaptor.forClass(String.class);
        verify(rabbitTemplate, atLeastOnce()).convertAndSend(eq(RabbitMQConfig.NOTIFICATION_USER_QUEUE), notifQueueCaptor.capture());
        assertThat(notifQueueCaptor.getAllValues())
                .anyMatch(json -> json.contains("\"sourceService\":\"agence-service\"")
                        && json.contains("\"type\":\"ALERTE_AGENCE\"")
                        && json.contains("\"destinataire\":\"client@driveaway.tn\""));
    }
}
