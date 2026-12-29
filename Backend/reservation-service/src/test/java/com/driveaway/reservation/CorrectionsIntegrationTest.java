package com.driveaway.reservation;

import com.driveaway.reservation.client.VehiculeClient;
import com.driveaway.reservation.client.VehiculeDto;
import com.driveaway.reservation.client.VehiculeDto.Categorie;
import com.driveaway.reservation.model.Reservation;
import com.driveaway.reservation.repository.ReservationRepository;
import com.fasterxml.jackson.databind.JsonNode;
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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Erreurs corrigées : chaque test échouait avant la correction. Un véhicule différent par test. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class CorrectionsIntegrationTest {

    @Autowired
    MockMvc mvc;
    @Autowired
    ObjectMapper json;
    @Autowired
    ReservationRepository reservations;
    @MockBean
    VehiculeClient vehiculeClient;
    @MockBean
    RabbitTemplate rabbitTemplate;

    @BeforeEach
    void flotte() {
        when(vehiculeClient.listerVehicules()).thenReturn(List.of(v(9701, "Citadine"), v(9702, "Citadine"),
                v(9703, "Compacte")));
    }

    @Test
    void dateDeDebutPasseeRefusee() throws Exception {
        LocalDate hier = LocalDate.now().minusDays(1);
        envoyer(post("/api/reservations"), corps(9710, hier, hier.plusDays(3))).andExpect(status().isBadRequest());
        // En modification, seule une nouvelle date de début passée est refusée
        long id = reserver(9710, 5);
        envoyer(put("/api/reservations/{id}", id), corps(9710, hier, hier.plusDays(3)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void voitureJamaisPartie_nEstPasEnRetard() throws Exception {
        long id = reserver(9711, 5);
        etablir(id);
        reculer(id);
        String retards = mvc.perform(get("/api/reservations/contrats/en-retard")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        for (JsonNode r : json.readTree(retards)) {
            assertThat(r.get("reservationId").asLong()).isNotEqualTo(id);
        }
    }

    @Test
    void contratResilie_neSeSignePlus() throws Exception {
        long id = reserver(9712, 5);
        long contrat = etablir(id);
        String code = code(contrat);
        mvc.perform(patch("/api/reservations/{id}/annulation", id)).andExpect(status().isOk());
        signer(contrat, code).andExpect(status().isConflict());
        mvc.perform(get("/api/reservations/contrats/{id}", contrat)).andExpect(jsonPath("$.signe").value(false));
    }

    @Test
    void codeDemandeAvantUnChangement_neSignePasLesNouvellesConditions() throws Exception {
        long id = reserver(9713, 5);
        long contrat = etablir(id);
        String code = code(contrat);
        envoyer(patch("/api/reservations/contrats/{id}/caution", contrat), "{\"caution\":900}")
                .andExpect(status().isOk());
        signer(contrat, code).andExpect(status().isConflict());

        code = code(contrat);
        LocalDate debut = LocalDate.now().plusDays(5);
        envoyer(put("/api/reservations/{id}", id), corps(9713, debut, debut.plusDays(5))).andExpect(status().isOk());
        signer(contrat, code).andExpect(status().isConflict());
        signer(contrat, code(contrat)).andExpect(status().isOk());
    }

    @Test
    void resiliationRefuseeQuandLaVoitureEstPartie() throws Exception {
        long contrat = etablir(reserver(9714, 5));
        signer(contrat, code(contrat)).andExpect(status().isOk());
        envoyer(patch("/api/reservations/contrats/{id}/depart", contrat), "{\"kilometrageDepart\":100}")
                .andExpect(status().isOk());
        mvc.perform(patch("/api/reservations/contrats/{id}/resiliation", contrat)).andExpect(status().isConflict());
        envoyer(patch("/api/reservations/contrats/{id}/retour", contrat), "{\"kilometrageRetour\":200}")
                .andExpect(status().isOk());
    }

    @Test
    void clientQuiChangeDeVoitureApresUnRemplacement_effaceLeRemplacement() throws Exception {
        long id = reserver(9701, 5);
        mvc.perform(post("/api/reservations/{id}/surclassement", id)).andExpect(status().isOk());
        LocalDate debut = LocalDate.now().plusDays(5);
        envoyer(put("/api/reservations/{id}", id), corps(9715, debut, debut.plusDays(2)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.vehiculeIdInitial").isEmpty());
    }

    @Test
    void remplacement_nePrendPasUneVoitureProposeeALaListeDAttente() throws Exception {
        LocalDate debut = LocalDate.now().plusDays(50);
        long occupante = reserver(9702, 50);
        String attente = corps(9702, debut, debut.plusDays(2)).replace("\"clientId\":1", "\"clientId\":2");
        envoyer(post("/api/reservations/attente"), attente).andExpect(status().isCreated());
        mvc.perform(patch("/api/reservations/{id}/annulation", occupante)).andExpect(status().isOk());

        long id = reserver(9701, 50);
        mvc.perform(post("/api/reservations/{id}/surclassement", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nouveauVehicule.idVehicule").value(9703));
    }

    @Test
    void demandesSimultanees_uneSeuleReservation() throws Exception {
        LocalDate debut = LocalDate.now().plusDays(5);
        int clients = 8;
        CountDownLatch depart = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(clients);
        List<Future<Integer>> reponses = new ArrayList<>();
        for (int i = 0; i < clients; i++) {
            reponses.add(pool.submit(() -> {
                depart.await();
                return envoyer(post("/api/reservations"), corps(9716, debut, debut.plusDays(2)))
                        .andReturn().getResponse().getStatus();
            }));
        }
        depart.countDown();
        List<Integer> statuts = new ArrayList<>();
        for (Future<Integer> r : reponses) {
            statuts.add(r.get());
        }
        pool.shutdown();
        assertThat(statuts).containsOnlyOnce(201);
        assertThat(statuts).filteredOn(s -> s == 409).hasSize(clients - 1);
    }

    // ---------- Aides ----------
    private static VehiculeDto v(long id, String categorie) {
        return new VehiculeDto(id, "TU-" + id, "Marque", "Modele", (int) (id - 9000), "DISPONIBLE",
                new Categorie(1L, categorie));
    }

    private static String corps(long vehiculeId, LocalDate debut, LocalDate fin) {
        return """
                {"clientId":1,"vehiculeId":%d,"agenceRetraitId":1,"dateDebut":"%s","dateFin":"%s","prixJournalier":100}
                """.formatted(vehiculeId, debut, fin);
    }

    private ResultActions envoyer(MockHttpServletRequestBuilder requete, String corps) throws Exception {
        return mvc.perform(requete.contentType(MediaType.APPLICATION_JSON).content(corps));
    }

    private JsonNode lire(ResultActions r) throws Exception {
        return json.readTree(r.andReturn().getResponse().getContentAsString());
    }

    private long reserver(long vehiculeId, int dansJours) throws Exception {
        LocalDate debut = LocalDate.now().plusDays(dansJours);
        return lire(envoyer(post("/api/reservations"), corps(vehiculeId, debut, debut.plusDays(2)))
                .andExpect(status().isCreated())).get("idReservation").asLong();
    }

    private long etablir(long reservationId) throws Exception {
        return lire(mvc.perform(post("/api/reservations/{id}/contrat", reservationId)).andExpect(status().isOk()))
                .get("idContrat").asLong();
    }

    private String code(long contratId) throws Exception {
        return lire(mvc.perform(post("/api/reservations/contrats/{id}/signature/code", contratId))
                .andExpect(status().isOk())).get("codeDemo").asText();
    }

    private ResultActions signer(long contratId, String code) throws Exception {
        return envoyer(post("/api/reservations/contrats/{id}/signature", contratId), "{\"code\":\"" + code + "\"}");
    }

    @Autowired
    org.springframework.jdbc.core.JdbcTemplate jdbc;

    /** Le temps a passé : la location devait finir il y a 3 jours. */
    private void reculer(long reservationId) {
        Reservation r = reservations.findById(reservationId).orElseThrow();
        r.setDateDebut(LocalDate.now().minusDays(6));
        r.setDateFin(LocalDate.now().minusDays(3));
        reservations.save(r);
        jdbc.update("update contrat set date_fin_prevue = ? where reservation_id = ?",
                LocalDate.now().minusDays(3), reservationId);
    }
}
