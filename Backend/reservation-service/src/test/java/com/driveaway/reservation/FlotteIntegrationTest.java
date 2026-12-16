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

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Scénario : le véhicule 950 part de l'agence 501 et est rendu à l'agence 502 (aller simple),
 * mais sa location suivante repart de 501 -> transfert obligatoire 502 -> 501, et 501 passe en DEFICIT.
 * Agences 501 / 502 et véhicule 950 réservés à ce test (la base H2 est partagée entre les classes de test).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class FlotteIntegrationTest {

    private static final int VEHICULE = 950;
    private static final int AGENCE_A = 501;
    private static final int AGENCE_B = 502;

    @Autowired
    MockMvc mvc;
    @Autowired
    ObjectMapper json;

    @MockBean
    VehiculeClient vehiculeClient;
    @MockBean
    RabbitTemplate rabbitTemplate;

    @Test
    void allerSimpleTransfertEtBilanDesAgences() throws Exception {
        LocalDate j = LocalDate.now();

        // 1. Aller simple A -> B (B encore inconnue = EQUILIBRE) : 3 jours × 100 + forfait 30 DT
        mvc.perform(post("/api/reservations").contentType(MediaType.APPLICATION_JSON)
                        .content(reservation(AGENCE_A, AGENCE_B, j.plusDays(2), j.plusDays(4))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.fraisAllerSimple").value(30.0))
                .andExpect(jsonPath("$.montantEstime").value(330.0));

        // 2. Location suivante du même véhicule, au départ de A
        long suivante = id(mvc.perform(post("/api/reservations").contentType(MediaType.APPLICATION_JSON)
                        .content(reservation(AGENCE_A, AGENCE_A, j.plusDays(6), j.plusDays(8))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.fraisAllerSimple").value(0.0))
                .andReturn().getResponse().getContentAsString());

        // 3. Le véhicule doit revenir de B vers A avant le départ de la réservation suivante
        mvc.perform(get("/api/reservations/flotte/transferts").param("horizon", "14"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.vehiculeId == %d)].agenceDepartId".formatted(VEHICULE)).value(AGENCE_B))
                .andExpect(jsonPath("$[?(@.vehiculeId == %d)].agenceArriveeId".formatted(VEHICULE)).value(AGENCE_A))
                .andExpect(jsonPath("$[?(@.vehiculeId == %d)].avantLe".formatted(VEHICULE))
                        .value(j.plusDays(6).toString()))
                .andExpect(jsonPath("$[?(@.vehiculeId == %d)].reservationSuivanteId".formatted(VEHICULE))
                        .value((int) suivante));

        // 4. Le soir du retour à B : A n'a plus de véhicule pour le départ du J+6 -> DEFICIT
        mvc.perform(get("/api/reservations/flotte/agences").param("date", j.plusDays(4).toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.agences[?(@.agenceId == %d)].statut".formatted(AGENCE_A)).value("DEFICIT"))
                .andExpect(jsonPath("$.agences[?(@.agenceId == %d)].stockMinimumPrevu".formatted(AGENCE_A)).value(-1))
                .andExpect(jsonPath("$.agences[?(@.agenceId == %d)].vehiculesPresents".formatted(AGENCE_B)).value(1));

        // 5. Devis : rendre un véhicule à A ce jour-là donne un bonus de 5 % (2 jours × 100 = 200 -> -10 DT)
        mvc.perform(get("/api/reservations/flotte/aller-simple/tarif")
                        .param("agenceRetrait", String.valueOf(AGENCE_B))
                        .param("agenceRetour", String.valueOf(AGENCE_A))
                        .param("dateDebut", j.plusDays(3).toString())
                        .param("dateFin", j.plusDays(4).toString())
                        .param("prixJournalier", "100"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statutAgenceRetour").value("DEFICIT"))
                .andExpect(jsonPath("$.fraisAllerSimple").value(-10.0))
                .andExpect(jsonPath("$.montantTotal").value(190.0));
    }

    @Test
    void horizonInvalideRenvoie400() throws Exception {
        mvc.perform(get("/api/reservations/flotte/transferts").param("horizon", "500"))
                .andExpect(status().isBadRequest());
    }

    private static String reservation(int retrait, int retour, LocalDate debut, LocalDate fin) {
        return """
                {"clientId":1,"vehiculeId":%d,"agenceRetraitId":%d,"agenceRetourId":%d,
                 "dateDebut":"%s","dateFin":"%s","prixJournalier":100}
                """.formatted(VEHICULE, retrait, retour, debut, fin);
    }

    private long id(String body) throws Exception {
        JsonNode n = json.readTree(body);
        return n.get("idReservation").asLong();
    }
}
