package com.driveaway.reservation;

import com.driveaway.reservation.client.UserClient;
import com.driveaway.reservation.client.VehiculeClient;
import com.driveaway.reservation.client.VehiculeDto;
import com.driveaway.reservation.client.VehiculeDto.Categorie;
import com.driveaway.reservation.config.RabbitMQConfig;
import com.driveaway.reservation.model.PropositionVehicule;
import com.driveaway.reservation.repository.DemandeAttenteRepository;
import com.driveaway.reservation.repository.PropositionVehiculeRepository;
import com.driveaway.reservation.repository.ReservationRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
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
import org.springframework.test.web.servlet.ResultActions;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** L'agence propose des voitures semblables à un client en attente, il en choisit une. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PropositionIntegrationTest {

    private static final LocalDate DEBUT = LocalDate.now().plusDays(40);
    private static final LocalDate FIN = DEBUT.plusDays(3);
    private static final long DEMANDEE = 7001, COMPACTE = 7002, CITADINE = 7003, BERLINE = 7004, PANNE = 7005,
            UTILITAIRE = 7006;
    private static final String ATTENTE = "/api/reservations/attente";

    @Autowired
    MockMvc mvc;
    @Autowired
    ObjectMapper json;
    @Autowired
    ReservationRepository reservations;
    @Autowired
    DemandeAttenteRepository demandes;
    @Autowired
    PropositionVehiculeRepository propositions;
    @MockBean
    VehiculeClient vehiculeClient;
    @MockBean
    UserClient userClient;
    @MockBean
    RabbitTemplate rabbitTemplate;

    long demande;

    @BeforeEach
    void preparer() throws Exception {
        when(vehiculeClient.listerVehicules()).thenReturn(List.of(v(DEMANDEE, "Compacte", "DISPONIBLE"),
                v(BERLINE, "Berline", "DISPONIBLE"), v(CITADINE, "Citadine", "DISPONIBLE"),
                v(COMPACTE, "Compacte", "DISPONIBLE"), v(PANNE, "Compacte", "EN_MAINTENANCE"),
                v(UTILITAIRE, "Utilitaire", "DISPONIBLE")));
        when(userClient.getUser(anyLong())).thenReturn(Map.of("email", "client@test.tn"));
        reserver(1, DEMANDEE).andExpect(status().isCreated());
        demande = inscrire(2, DEMANDEE);
    }

    @AfterEach
    void nettoyer() {
        propositions.deleteAll();
        demandes.deleteAll(demandes.findAll().stream().filter(d -> concerne(d.getVehiculeId())).toList());
        reservations.deleteAll(reservations.findAll().stream().filter(r -> concerne(r.getVehiculeId())).toList());
    }

    @Test
    void chercheDesVoituresLibresMemeCategoriePuisSuperieure() throws Exception {
        mvc.perform(get(ATTENTE + "/{id}/voitures-semblables", demande)).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].vehiculeId").value(COMPACTE))
                .andExpect(jsonPath("$[0].memeCategorie").value(true))
                .andExpect(jsonPath("$[1].vehiculeId").value(BERLINE))
                .andExpect(jsonPath("$[1].memeCategorie").value(false));
        reserver(5, COMPACTE).andExpect(status().isCreated());
        mvc.perform(get(ATTENTE + "/{id}/voitures-semblables", demande))
                .andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void scenarioComplet_proposition_notification_blocage_acceptation() throws Exception {
        JsonNode d = lire(proposer(demande, COMPACTE, 90, BERLINE, 200).andExpect(status().isCreated())
                .andExpect(jsonPath("$.statut").value("EN_ATTENTE")).andExpect(jsonPath("$.position").value(1)));
        JsonNode moinsChere = d.get("propositions").get(0);
        assertThat(moinsChere.get("montantEstime").asDouble()).isEqualTo(360);      // 4 jours x 90
        assertThat(moinsChere.get("differencePrix").asDouble()).isEqualTo(-40);     // au lieu de 4 x 100
        verify(rabbitTemplate).convertAndSend(eq(RabbitMQConfig.EXCHANGE_EVENEMENTS),
                eq(RabbitMQConfig.ATTENTE_PROPOSITION), argThat((Object m) -> m.toString().contains("\"destinataire\":\"client@test.tn\"")
                        && m.toString().contains("90 DT/jour")), any(MessagePostProcessor.class));

        // Voitures bloquées pour ce client : ni réservation, ni date libre dans le calendrier
        reserver(9, BERLINE).andExpect(status().isConflict());
        calendrierLibre(BERLINE, false);
        proposer(demande, COMPACTE, 90).andExpect(status().isConflict());

        long choix = moinsChere.get("idProposition").asLong();
        JsonNode accepte = lire(accepter(demande, choix).andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("ACCEPTEE"))
                .andExpect(jsonPath("$.propositions[0].statut").value("ACCEPTEE"))
                .andExpect(jsonPath("$.propositions[1].statut").value("RETIREE")));
        mvc.perform(get("/api/reservations/{id}", accepte.get("reservationId").asLong()))
                .andExpect(jsonPath("$.clientId").value(2)).andExpect(jsonPath("$.vehiculeId").value(COMPACTE))
                .andExpect(jsonPath("$.montantEstime").value(360.0));
        calendrierLibre(BERLINE, true);
        reserver(9, BERLINE).andExpect(status().isCreated());
        accepter(demande, choix).andExpect(status().isConflict());
    }

    @Test
    void refuser_gardeLaPlaceEtLibereLesVoitures() throws Exception {
        proposer(demande, COMPACTE, 90).andExpect(status().isCreated());
        mvc.perform(post(ATTENTE + "/{id}/propositions/refuser", demande)).andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("EN_ATTENTE")).andExpect(jsonPath("$.position").value(1))
                .andExpect(jsonPath("$.propositions[0].statut").value("REFUSEE"));
        mvc.perform(post(ATTENTE + "/{id}/propositions/refuser", demande)).andExpect(status().isConflict());
        reserver(9, COMPACTE).andExpect(status().isCreated());
        proposer(demande, BERLINE, 200).andExpect(status().isCreated());   // l'agence peut réessayer
    }

    @Test
    void sansReponse_expireMaisLeClientResteDansLaFile() throws Exception {
        JsonNode d = lire(proposer(demande, COMPACTE, 90));
        long id = d.get("propositions").get(0).get("idProposition").asLong();
        PropositionVehicule p = propositions.findById(id).orElseThrow();
        p.setExpireA(LocalDateTime.now().minusMinutes(1));
        propositions.save(p);

        accepter(demande, id).andExpect(status().isConflict()).andExpect(jsonPath("$.message").value(containsString("expiré")));
        reserver(9, COMPACTE).andExpect(status().isCreated());
        mvc.perform(post(ATTENTE + "/traitement")).andExpect(status().isOk());
        mvc.perform(get(ATTENTE + "/{id}", demande)).andExpect(jsonPath("$.statut").value("EN_ATTENTE"))
                .andExpect(jsonPath("$.propositions[0].statut").value("EXPIREE"));
        proposer(demande, BERLINE, 200).andExpect(status().isCreated());
    }

    @Test
    void refuseUneVoitureNonSemblableOccupeeOuEnDouble() throws Exception {
        proposer(demande, CITADINE, 50).andExpect(status().isConflict());    // catégorie inférieure
        proposer(demande, PANNE, 50).andExpect(status().isConflict());
        proposer(demande, COMPACTE, 90, COMPACTE, 90).andExpect(status().isBadRequest());
        proposer(demande).andExpect(status().isBadRequest());
        proposer(demande, COMPACTE, 0).andExpect(status().isBadRequest());
        proposer(999999).andExpect(status().isBadRequest());
        assertThat(propositions.count()).isZero();
        when(vehiculeClient.listerVehicules()).thenReturn(null);
        mvc.perform(get(ATTENTE + "/{id}/voitures-semblables", demande)).andExpect(status().isServiceUnavailable());
    }

    @Test
    void uneVoitureNEstJamaisProposeeADeuxClients() throws Exception {
        long autre = inscrire(3, DEMANDEE);
        proposer(demande, COMPACTE, 90).andExpect(status().isCreated());
        proposer(autre, COMPACTE, 90).andExpect(status().isConflict());
        // Quitter la file libère la voiture
        mvc.perform(delete(ATTENTE + "/{id}", demande)).andExpect(status().isOk());
        proposer(autre, COMPACTE, 90).andExpect(status().isCreated());
        // Une proposition ne s'accepte qu'avec sa propre demande
        long id = propositions.findByDemandeIdOrderByIdProposition(autre).get(0).getIdProposition();
        accepter(demande, id).andExpect(status().isNotFound());
    }

    @Test
    void laVoitureDemandeeSeLibereAussi() throws Exception {
        long suivant = inscrire(3, DEMANDEE);
        long id = lire(proposer(demande, COMPACTE, 90)).get("propositions").get(0).get("idProposition").asLong();
        long reservation = reservations.findAll().stream().filter(r -> r.getVehiculeId() == DEMANDEE)
                .findFirst().orElseThrow().getIdReservation();
        mvc.perform(patch("/api/reservations/{id}/annulation", reservation)).andExpect(status().isOk());
        mvc.perform(get(ATTENTE + "/{id}", demande)).andExpect(jsonPath("$.statut").value("OFFRE_ENVOYEE"));

        // Il préfère la voiture proposée : celle qu'il attendait passe au client suivant
        accepter(demande, id).andExpect(status().isOk());
        mvc.perform(get(ATTENTE + "/{id}", suivant)).andExpect(jsonPath("$.statut").value("OFFRE_ENVOYEE"));
    }

    @Test
    void deuxClicsEnMemeTemps_uneSeuleReservation() throws Exception {
        JsonNode p = lire(proposer(demande, COMPACTE, 90, BERLINE, 200)).get("propositions");
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Future<Integer>> reponses = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                long id = p.get(i).get("idProposition").asLong();
                reponses.add(pool.submit(() -> accepter(demande, id).andReturn().getResponse().getStatus()));
            }
            List<Integer> statuts = new ArrayList<>();
            for (Future<Integer> r : reponses) {
                statuts.add(r.get());
            }
            assertThat(statuts).containsExactlyInAnyOrder(200, 409);
        } finally {
            pool.shutdown();
        }
        assertThat(reservations.findAll().stream().filter(r -> r.getClientId() == 2 && concerne(r.getVehiculeId())))
                .hasSize(1);
    }

    // ---------- Outils ----------

    private static boolean concerne(Long vehiculeId) {
        return vehiculeId >= 7001 && vehiculeId <= 7006;
    }

    private static VehiculeDto v(long id, String categorie, String statut) {
        return new VehiculeDto(id, "TU-" + id, "Marque", "Modele" + id, 1000, statut, new Categorie(1L, categorie));
    }

    private String corps(long client, long vehicule) {
        return """
                {"clientId":%d,"vehiculeId":%d,"agenceRetraitId":1,"dateDebut":"%s","dateFin":"%s","prixJournalier":100}
                """.formatted(client, vehicule, DEBUT, FIN);
    }

    private ResultActions envoyer(String url, String corps) throws Exception {
        return mvc.perform(post(url).contentType(MediaType.APPLICATION_JSON).content(corps));
    }

    private ResultActions reserver(long client, long vehicule) throws Exception {
        return envoyer("/api/reservations", corps(client, vehicule));
    }

    private long inscrire(long client, long vehicule) throws Exception {
        return lire(envoyer(ATTENTE, corps(client, vehicule)).andExpect(status().isCreated())).get("idDemande").asLong();
    }

    private ResultActions proposer(long id, long... voituresEtPrix) throws Exception {
        List<String> voitures = new ArrayList<>();
        for (int i = 0; i + 1 < voituresEtPrix.length; i += 2) {
            voitures.add("{\"vehiculeId\":" + voituresEtPrix[i] + ",\"prixJournalier\":" + voituresEtPrix[i + 1] + "}");
        }
        return envoyer(ATTENTE + "/" + id + "/propositions", "{\"voitures\":[" + String.join(",", voitures) + "]}");
    }

    private ResultActions accepter(long demandeId, long id) throws Exception {
        return mvc.perform(post(ATTENTE + "/{d}/propositions/{p}/accepter", demandeId, id));
    }

    private void calendrierLibre(long vehicule, boolean libre) throws Exception {
        mvc.perform(get("/api/reservations/calendrier-prix").param("vehiculeId", "" + vehicule)
                        .param("debutFenetre", "" + DEBUT).param("finFenetre", "" + FIN).param("duree", "4")
                        .param("prixJournalier", "100").param("agenceRetrait", "1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.offres[0].disponible").value(libre));
    }

    private JsonNode lire(ResultActions r) throws Exception {
        return json.readTree(r.andReturn().getResponse().getContentAsString());
    }
}
