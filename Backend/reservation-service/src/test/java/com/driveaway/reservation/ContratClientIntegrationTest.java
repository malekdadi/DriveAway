package com.driveaway.reservation;

import com.driveaway.reservation.client.VehiculeClient;
import com.driveaway.reservation.client.VehiculeDto;
import com.driveaway.reservation.client.VehiculeDto.Categorie;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Fin du parcours client : le contrat est établi tout de suite et reste lié à la réservation et au client. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class ContratClientIntegrationTest {

    private static final long CLIENT = 77L;
    private static final long CLIO = 9601L;
    private static final long GOLF = 9602L;
    private static final long X5 = 9603L;

    @Autowired
    MockMvc mvc;
    @Autowired
    ObjectMapper json;
    @MockBean
    VehiculeClient vehiculeClient;
    @MockBean
    RabbitTemplate rabbitTemplate;

    @BeforeEach
    void flotte() {
        List<VehiculeDto> flotte = List.of(v(CLIO, "Citadine"), v(GOLF, "Compacte"), v(X5, "SUV"));
        when(vehiculeClient.listerVehicules()).thenReturn(flotte);
        flotte.forEach(v -> when(vehiculeClient.getVehicule(v.idVehicule())).thenReturn(v));
    }

    @Test
    void contratEtabliUneSeuleFois_reservationConfirmeeEtLieeAuClient() throws Exception {
        long id = reserver(CLIO);
        long contratId = etablir(id);

        mvc.perform(post("/api/reservations/{id}/contrat", id))
                .andExpect(status().isOk()).andExpect(jsonPath("$.idContrat").value(contratId));
        mvc.perform(get("/api/reservations/contrats/{id}", contratId))
                .andExpect(jsonPath("$.clientId").value(CLIENT))
                .andExpect(jsonPath("$.vehiculeId").value(CLIO))
                .andExpect(jsonPath("$.caution").value(500))
                .andExpect(jsonPath("$.montantTotal").value(300.00))
                .andExpect(jsonPath("$.dateCreation").isNotEmpty())
                .andExpect(jsonPath("$.signe").value(false));
        // Vue de l'admin : la réservation du client est là, confirmée
        mvc.perform(get("/api/reservations").param("clientId", String.valueOf(CLIENT)))
                .andExpect(jsonPath("$.content[0].idReservation").value(id))
                .andExpect(jsonPath("$.content[0].statut").value("CONFIRMEE"));
        mvc.perform(get("/api/reservations/contrats/{id}/pdf", contratId)).andExpect(status().isOk());
    }

    @Test
    void suvSansAssurance_pasDeContrat_etReservationToujoursEnAttente() throws Exception {
        long id = reserver(X5);
        mvc.perform(post("/api/reservations/{id}/contrat", id)).andExpect(status().isConflict());
        mvc.perform(get("/api/reservations/{id}", id)).andExpect(jsonPath("$.statut").value("EN_ATTENTE"));
        mvc.perform(get("/api/reservations/{id}/contrat", id)).andExpect(status().isNotFound());
    }

    @Test
    void contratNonSigne_suitLaModificationEtLeRemplacementDeVoiture() throws Exception {
        long id = reserver(CLIO);
        etablir(id);
        LocalDate debut = LocalDate.now().plusDays(20);
        mvc.perform(put("/api/reservations/{id}", id).contentType(MediaType.APPLICATION_JSON)
                .content(corps(CLIO, debut, debut.plusDays(3)))).andExpect(status().isOk());
        mvc.perform(get("/api/reservations/{id}/contrat", id))
                .andExpect(jsonPath("$.montantTotal").value(400.00))
                .andExpect(jsonPath("$.dateFinPrevue").value(debut.plusDays(3).toString()));

        mvc.perform(post("/api/reservations/{id}/surclassement", id)).andExpect(status().isOk());
        mvc.perform(get("/api/reservations/{id}/contrat", id)).andExpect(jsonPath("$.vehiculeId").value(GOLF));
    }

    @Test
    void contratSigne_bloqueLeRemplacement_etAnnulationResilieLeContrat() throws Exception {
        long id = reserver(CLIO);
        signer(etablir(id));
        mvc.perform(post("/api/reservations/{id}/surclassement", id))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(containsString("signé")));

        mvc.perform(patch("/api/reservations/{id}/annulation", id)).andExpect(status().isOk());
        mvc.perform(get("/api/reservations/{id}/contrat", id)).andExpect(jsonPath("$.statut").value("RESILIE"));
    }

    @Test
    void annulationRefuseeQuandLaVoitureEstPartie() throws Exception {
        long id = reserver(CLIO);
        long contratId = etablir(id);
        signer(contratId);
        mvc.perform(patch("/api/reservations/contrats/{id}/depart", contratId)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"kilometrageDepart\":1000}"))
                .andExpect(status().isOk());
        mvc.perform(patch("/api/reservations/{id}/annulation", id)).andExpect(status().isConflict());
        mvc.perform(get("/api/reservations/{id}", id)).andExpect(jsonPath("$.statut").value("CONFIRMEE"));
    }

    // ---------- Aides ----------
    private static VehiculeDto v(long id, String categorie) {
        return new VehiculeDto(id, "TU-" + id, "Marque", "Modele", 1000, "DISPONIBLE", new Categorie(1L, categorie));
    }

    private static String corps(long vehiculeId, LocalDate debut, LocalDate fin) {
        return """
                {"clientId":%d,"vehiculeId":%d,"agenceRetraitId":1,"dateDebut":"%s","dateFin":"%s","prixJournalier":100}
                """.formatted(CLIENT, vehiculeId, debut, fin);
    }

    private long reserver(long vehiculeId) throws Exception {
        LocalDate debut = LocalDate.now().plusDays(10);
        return champ(mvc.perform(post("/api/reservations").contentType(MediaType.APPLICATION_JSON)
                        .content(corps(vehiculeId, debut, debut.plusDays(2))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "idReservation");
    }

    private long etablir(long reservationId) throws Exception {
        return champ(mvc.perform(post("/api/reservations/{id}/contrat", reservationId))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "idContrat");
    }

    private void signer(long contratId) throws Exception {
        String code = json.readTree(mvc.perform(post("/api/reservations/contrats/{id}/signature/code", contratId))
                .andReturn().getResponse().getContentAsString()).get("codeDemo").asText();
        mvc.perform(post("/api/reservations/contrats/{id}/signature", contratId)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"%s\"}".formatted(code)))
                .andExpect(status().isOk());
    }

    private long champ(String body, String nom) throws Exception {
        return json.readTree(body).get(nom).asLong();
    }
}
