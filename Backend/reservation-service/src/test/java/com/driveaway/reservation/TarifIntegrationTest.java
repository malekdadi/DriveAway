package com.driveaway.reservation;

import com.driveaway.reservation.client.TarifClient;
import com.driveaway.reservation.client.TarifClient.TarifVehicule;
import com.driveaway.reservation.client.VehiculeClient;
import com.driveaway.reservation.client.VehiculeDto;
import com.driveaway.reservation.repository.DemandeAttenteRepository;
import com.driveaway.reservation.repository.PropositionVehiculeRepository;
import com.driveaway.reservation.repository.ReservationRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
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

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Le prix envoyé par le navigateur ne décide jamais du montant. Véhicules 7601 à 7699 réservés à ce test. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class TarifIntegrationTest {

    private static final long SUV = 7601, BERLINE = 7602, SANS_TARIF = 7603, HORS_CATALOGUE = 7604;
    private static final LocalDate DEBUT = LocalDate.now().plusDays(20);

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
    TarifClient tarifClient;
    @MockBean
    VehiculeClient vehiculeClient;
    @MockBean
    RabbitTemplate rabbitTemplate;

    @BeforeEach
    void preparer() {
        tarifs(285);
    }

    @AfterEach
    void nettoyer() {
        propositions.deleteAll(propositions.findAll().stream().filter(p -> p.getVehiculeId() / 100 == 76).toList());
        demandes.deleteAll(demandes.findAll().stream().filter(d -> d.getVehiculeId() / 100 == 76).toList());
        reservations.deleteAll(reservations.findAll().stream().filter(r -> r.getVehiculeId() / 100 == 76).toList());
    }

    @Test
    void prixTruque_remplaceParLeTarifOfficiel() throws Exception {
        envoyer(post("/api/reservations"), 1, SUV, 2, "0.01").andExpect(status().isCreated())
                .andExpect(jsonPath("$.prixJournalier").value(285))
                .andExpect(jsonPath("$.montantEstime").value(570.00));
    }

    @Test
    void vehiculeSansTarif_400() throws Exception {
        envoyer(post("/api/reservations"), 1, SANS_TARIF, 2, "100").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("Aucun tarif")));
    }

    @Test
    void tarifNonVerifiable_prixEnvoyeConserve() throws Exception {
        envoyer(post("/api/reservations"), 1, HORS_CATALOGUE, 2, "100").andExpect(status().isCreated())
                .andExpect(jsonPath("$.prixJournalier").value(100));
        when(tarifClient.listerTarifs()).thenReturn(null);   // facturation-service arrêté
        envoyer(post("/api/reservations"), 1, SUV, 2, "100").andExpect(status().isCreated())
                .andExpect(jsonPath("$.prixJournalier").value(100));
    }

    @Test
    void modification_memeVoitureGardeLePrixConvenu_autreVoitureSuitSonTarif() throws Exception {
        long id = lire(envoyer(post("/api/reservations"), 1, SUV, 2, "285")).get("idReservation").asLong();
        tarifs(300);
        envoyer(put("/api/reservations/{id}", id), 1, SUV, 3, "0.01").andExpect(status().isOk())
                .andExpect(jsonPath("$.prixJournalier").value(285))
                .andExpect(jsonPath("$.montantEstime").value(855.00));
        envoyer(put("/api/reservations/{id}", id), 1, BERLINE, 2, "0.01").andExpect(status().isOk())
                .andExpect(jsonPath("$.prixJournalier").value(490))
                .andExpect(jsonPath("$.montantEstime").value(980.00));
    }

    @Test
    void listeAttente_tarifOfficielALInscription_puisPrixAnnonceRespecte() throws Exception {
        long prise = lire(envoyer(post("/api/reservations"), 1, SUV, 2, "285")).get("idReservation").asLong();
        long demande = lire(envoyer(post("/api/reservations/attente"), 2, SUV, 2, "0.01")
                .andExpect(status().isCreated()).andExpect(jsonPath("$.prixJournalier").value(285)))
                .get("idDemande").asLong();
        tarifs(300);
        mvc.perform(delete("/api/reservations/{id}", prise)).andExpect(status().isNoContent());
        long creee = lire(mvc.perform(post("/api/reservations/attente/{id}/accepter", demande))
                .andExpect(status().isOk())).get("reservationId").asLong();
        mvc.perform(get("/api/reservations/{id}", creee)).andExpect(jsonPath("$.prixJournalier").value(285));
    }

    @Test
    void proposition_prixTruqueRemplaceParLeTarifOfficiel() throws Exception {
        when(vehiculeClient.listerVehicules()).thenReturn(List.of(voiture(SUV, "Berline"), voiture(BERLINE, "Berline")));
        envoyer(post("/api/reservations"), 1, SUV, 2, "285").andExpect(status().isCreated());
        long demande = lire(envoyer(post("/api/reservations/attente"), 2, SUV, 2, "285")).get("idDemande").asLong();
        mvc.perform(post("/api/reservations/attente/{id}/propositions", demande).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"voitures\":[{\"vehiculeId\":" + BERLINE + ",\"prixJournalier\":0.01}]}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.propositions[0].prixJournalier").value(490));
    }

    private static VehiculeDto voiture(long id, String categorie) {
        return new VehiculeDto(id, "TU-" + id, "Test", "Modele", 1000, "DISPONIBLE",
                new VehiculeDto.Categorie(1L, categorie));
    }

    private void tarifs(int prixSuv) {
        when(tarifClient.listerTarifs()).thenReturn(List.of(tarif("vehicule-" + SUV, prixSuv),
                tarif("vehicule-" + BERLINE, 490), new TarifVehicule("vehicule-" + SANS_TARIF, null),
                tarif("clio", 145)));
    }

    private static TarifVehicule tarif(String id, int prix) {
        return new TarifVehicule(id, BigDecimal.valueOf(prix));
    }

    private ResultActions envoyer(MockHttpServletRequestBuilder requete, long client, long vehicule, int jours,
                                  String prix) throws Exception {
        return mvc.perform(requete.contentType(MediaType.APPLICATION_JSON).content("""
                {"clientId":%d,"vehiculeId":%d,"agenceRetraitId":1,"dateDebut":"%s","dateFin":"%s","prixJournalier":%s}"""
                .formatted(client, vehicule, DEBUT, DEBUT.plusDays(jours - 1), prix)));
    }

    private JsonNode lire(ResultActions r) throws Exception {
        return json.readTree(r.andReturn().getResponse().getContentAsString());
    }
}
