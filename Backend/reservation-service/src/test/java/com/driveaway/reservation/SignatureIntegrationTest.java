package com.driveaway.reservation;

import com.driveaway.reservation.client.VehiculeClient;
import com.driveaway.reservation.config.RabbitMQConfig;
import com.driveaway.reservation.model.Contrat;
import com.driveaway.reservation.repository.ContratRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.MessagePostProcessor;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.matchesPattern;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SignatureIntegrationTest {

    @Autowired
    MockMvc mvc;
    @Autowired
    ObjectMapper json;
    @Autowired
    ContratRepository contratRepository;

    @MockBean
    VehiculeClient vehiculeClient;
    @MockBean
    RabbitTemplate rabbitTemplate;

    @Test
    void signatureScelleLeContratEtLeQrCodeDetecteUneFalsification() throws Exception {
        long contratId = creerContrat(980, LocalDate.now().plusDays(1));

        // Pas de départ sans signature
        mvc.perform(depart(contratId)).andExpect(status().isConflict());

        // 1. Code OTP (renvoyé en mode démo)
        String code = demanderCode(contratId);
        assertThat(code).matches("\\d{6}");

        // 2. Mauvais code : refusé, il reste 2 tentatives
        mvc.perform(signer(contratId, autreCode(code)))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(containsString("Tentative(s) restante(s) : 2")));

        // Bon code : contrat signé et scellé
        String codeVerification = json.readTree(mvc.perform(signer(contratId, code))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.signe").value(true))
                        .andExpect(jsonPath("$.versionContrat").value(1))
                        .andExpect(jsonPath("$.codeVerification", matchesPattern("[A-Z2-9]{16}")))
                        .andReturn().getResponse().getContentAsString())
                .get("codeVerification").asText();
        verify(rabbitTemplate).convertAndSend(eq(RabbitMQConfig.EXCHANGE_EVENEMENTS), eq(RabbitMQConfig.CONTRAT_SIGNE),
                contains("\"contratId\":" + contratId + ","), any(MessagePostProcessor.class));

        // Déjà signé : pas de nouveau code ; la caution acceptée à la signature est figée
        mvc.perform(post("/api/reservations/contrats/{id}/signature/code", contratId)).andExpect(status().isConflict());
        mvc.perform(patch("/api/reservations/contrats/{id}/caution", contratId).contentType(MediaType.APPLICATION_JSON)
                .content("{\"caution\":10}")).andExpect(status().isConflict());

        // 3. Vérification : authentique (JSON et page HTML pour le téléphone)
        mvc.perform(verifierJson(codeVerification))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.authentique").value(true))
                .andExpect(jsonPath("$.resultat").value("AUTHENTIQUE"))
                .andExpect(jsonPath("$.caution").value(500.0));
        mvc.perform(get("/api/reservations/contrats/verifier/{c}", codeVerification).accept(MediaType.TEXT_HTML))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Contrat authentique")));

        // Le PDF contient le bloc de signature (et le QR code)
        byte[] pdf = mvc.perform(get("/api/reservations/contrats/{id}/pdf", contratId))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
        assertThat(new String(pdf, 0, 5, StandardCharsets.ISO_8859_1)).isEqualTo("%PDF-");

        // Prolongation autorisée = avenant : nouvelle version, sceau recalculé, toujours authentique
        long reservationId = contratRepository.findById(contratId).orElseThrow().getReservation().getIdReservation();
        mvc.perform(patch("/api/reservations/{id}/prolongation", reservationId).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nouvelleDateFin\":\"%s\"}".formatted(LocalDate.now().plusDays(6))))
                .andExpect(status().isOk());
        mvc.perform(verifierJson(codeVerification))
                .andExpect(jsonPath("$.authentique").value(true))
                .andExpect(jsonPath("$.version").value(2));

        // Falsification : la caution est modifiée directement en base, hors de l'application
        Contrat c = contratRepository.findById(contratId).orElseThrow();
        c.setCaution(new BigDecimal("1.00"));
        contratRepository.save(c);

        mvc.perform(verifierJson(codeVerification))
                .andExpect(jsonPath("$.authentique").value(false))
                .andExpect(jsonPath("$.resultat").value("MODIFIE"));
        mvc.perform(get("/api/reservations/contrats/verifier/{c}", codeVerification).accept(MediaType.TEXT_HTML))
                .andExpect(content().string(containsString("Contrat modifié après signature")));
    }

    @Test
    void troisMauvaisCodesBloquentLeCode() throws Exception {
        long contratId = creerContrat(981, LocalDate.now().plusDays(1));
        String code = demanderCode(contratId);
        String faux = autreCode(code);

        mvc.perform(signer(contratId, faux)).andExpect(status().isBadRequest());
        mvc.perform(signer(contratId, faux)).andExpect(status().isBadRequest());
        mvc.perform(signer(contratId, faux))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(containsString("Plus aucune tentative")));

        // Le bon code ne marche plus : il faut en redemander un
        mvc.perform(signer(contratId, code)).andExpect(status().isConflict());
        String nouveau = demanderCode(contratId);
        mvc.perform(signer(contratId, nouveau)).andExpect(status().isOk());
    }

    @Test
    void codeInconnuOuMalForme() throws Exception {
        mvc.perform(verifierJson("ZZZZZZZZZZZZZZZZ")).andExpect(status().isNotFound());
        mvc.perform(get("/api/reservations/contrats/verifier/ZZZZZZZZZZZZZZZZ").accept(MediaType.TEXT_HTML))
                .andExpect(status().isNotFound())
                .andExpect(content().string(containsString("Document non reconnu")));
        mvc.perform(post("/api/reservations/contrats/{id}/signature", 1).contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"12ab\"}")).andExpect(status().isBadRequest());
    }

    // ---------- Helpers ----------

    private long creerContrat(long vehiculeId, LocalDate debut) throws Exception {
        long reservationId = id(mvc.perform(post("/api/reservations").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"clientId":1,"vehiculeId":%d,"agenceRetraitId":1,
                                 "dateDebut":"%s","dateFin":"%s","prixJournalier":100}
                                """.formatted(vehiculeId, debut, debut.plusDays(3))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "idReservation");
        mvc.perform(patch("/api/reservations/{id}/confirmation", reservationId)).andExpect(status().isOk());
        return id(mvc.perform(post("/api/reservations/contrats").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reservationId\":%d,\"caution\":500}".formatted(reservationId)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "idContrat");
    }

    private String demanderCode(long contratId) throws Exception {
        return json.readTree(mvc.perform(post("/api/reservations/contrats/{id}/signature/code", contratId))
                        .andExpect(status().isOk()).andReturn().getResponse().getContentAsString())
                .get("codeDemo").asText();
    }

    private static org.springframework.test.web.servlet.RequestBuilder signer(long contratId, String code) {
        return post("/api/reservations/contrats/{id}/signature", contratId).contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"%s\"}".formatted(code));
    }

    private static org.springframework.test.web.servlet.RequestBuilder depart(long contratId) {
        return patch("/api/reservations/contrats/{id}/depart", contratId).contentType(MediaType.APPLICATION_JSON)
                .content("{\"kilometrageDepart\":10000}");
    }

    private static org.springframework.test.web.servlet.RequestBuilder verifierJson(String code) {
        return get("/api/reservations/contrats/verifier/{c}", code).accept(MediaType.APPLICATION_JSON);
    }

    private static String autreCode(String code) {
        return code.equals("000000") ? "111111" : "000000";
    }

    private long id(String body, String champ) throws Exception {
        JsonNode n = json.readTree(body);
        return n.get(champ).asLong();
    }
}
