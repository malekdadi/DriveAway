package com.driveaway.reservation;

import com.driveaway.reservation.client.VehiculeClient;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;

import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Flux complet sur H2 : réservation -> confirmation -> contrat -> départ -> retour.
 * VehiculeClient et RabbitTemplate sont simulés ; utilisateur-service et agence-service
 * sont injoignables (pas d'Eureka) : leurs fallbacks laissent passer la création.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ReservationFluxIntegrationTest {

    @Autowired
    MockMvc mvc;
    @Autowired
    ObjectMapper json;

    @MockBean
    VehiculeClient vehiculeClient;
    @MockBean
    RabbitTemplate rabbitTemplate;

    @Test
    void fluxCompletPublieLocationTerminee() throws Exception {
        long vehiculeId = 7;
        LocalDate debut = LocalDate.now().plusDays(1);
        LocalDate fin = debut.plusDays(3);

        // Aucun conflit au départ
        mvc.perform(get("/api/reservations/conflits").param("vehiculeId", String.valueOf(vehiculeId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enConflit").value(false))
                .andExpect(jsonPath("$.reservationId").isEmpty())
                .andExpect(jsonPath("$.vehiculeId").value(vehiculeId));

        long reservationId = idDe(mvc.perform(post("/api/reservations").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"clientId":1,"vehiculeId":%d,"agenceRetraitId":1,
                                 "dateDebut":"%s","dateFin":"%s","prixJournalier":100}
                                """.formatted(vehiculeId, debut, fin)))
                .andExpect(status().isCreated()), "idReservation");

        mvc.perform(patch("/api/reservations/{id}/confirmation", reservationId)).andExpect(status().isOk());

        // La réservation confirmée est maintenant un conflit pour maintenance-service
        mvc.perform(get("/api/reservations/conflits").param("vehiculeId", String.valueOf(vehiculeId)))
                .andExpect(jsonPath("$.enConflit").value(true))
                .andExpect(jsonPath("$.reservationId").value(reservationId));

        long contratId = idDe(mvc.perform(post("/api/reservations/contrats").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reservationId\":%d,\"caution\":500}".formatted(reservationId)))
                .andExpect(status().isCreated()), "idContrat");

        signer(contratId);
        mvc.perform(patch("/api/reservations/contrats/{id}/depart", contratId).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dateDebutEffective\":\"%s\",\"kilometrageDepart\":10000}".formatted(debut)))
                .andExpect(status().isOk());
        verify(vehiculeClient).changerStatut(vehiculeId, VehiculeClient.STATUT_LOUE);

        mvc.perform(patch("/api/reservations/contrats/{id}/retour", contratId).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dateRetourEffective\":\"%s\",\"kilometrageRetour\":10200}".formatted(fin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("TERMINE"));

        verify(rabbitTemplate).convertAndSend("location.terminee", "7:10200");
        verify(vehiculeClient).changerStatut(vehiculeId, VehiculeClient.STATUT_DISPONIBLE);
        verify(vehiculeClient).changerKilometrage(vehiculeId, 10200);
    }

    @Test
    void apiDocsEtHealthDisponibles() throws Exception {
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/reservations/conflits']").exists());
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }

    /** Swagger : jeton bearer sur toute l'API, vrais codes de retour et format des erreurs. */
    @Test
    void swaggerDocumenteLeJetonEtLesCodes() throws Exception {
        String creation = "$.paths['/api/reservations'].post.responses";
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andExpect(jsonPath("$.components.securitySchemes.bearerAuth.scheme").value("bearer"))
                .andExpect(jsonPath("$.security[0].bearerAuth").exists())
                .andExpect(jsonPath("$.components.schemas.Erreur.properties.message").exists())
                .andExpect(jsonPath(creation + "['200']").doesNotExist())
                .andExpect(jsonPath(creation + "['201'].content['*/*'].schema.$ref")
                        .value("#/components/schemas/ReservationResponse"))
                .andExpect(jsonPath(creation + "['400']").exists())
                .andExpect(jsonPath(creation + "['401']").exists())
                .andExpect(jsonPath(creation + "['403']").exists())
                .andExpect(jsonPath(creation + "['409'].content['application/json'].schema.$ref")
                        .value("#/components/schemas/Erreur"));
    }

    private long idDe(org.springframework.test.web.servlet.ResultActions res, String champ) throws Exception {
        JsonNode body = json.readTree(res.andReturn().getResponse().getContentAsString());
        return body.get(champ).asLong();
    }

    /** Signature électronique (mode démo : le code OTP est renvoyé dans la réponse). */
    private void signer(long contratId) throws Exception {
        String code = json.readTree(mvc.perform(post("/api/reservations/contrats/{id}/signature/code", contratId))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).get("codeDemo").asText();
        mvc.perform(post("/api/reservations/contrats/{id}/signature", contratId).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"%s\"}".formatted(code)))
                .andExpect(status().isOk());
    }
}
