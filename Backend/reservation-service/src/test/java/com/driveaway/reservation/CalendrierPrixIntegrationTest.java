package com.driveaway.reservation;

import com.driveaway.reservation.client.VehiculeClient;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.LocalDate;

import static org.hamcrest.Matchers.hasSize;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Calendrier des prix pour le véhicule 970 (réservé à ce test), déjà réservé du J+10 au J+12. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class CalendrierPrixIntegrationTest {

    private static final int VEHICULE = 970;

    @Autowired
    MockMvc mvc;

    @MockBean
    VehiculeClient vehiculeClient;
    @MockBean
    RabbitTemplate rabbitTemplate;

    @Test
    void calendrierMarqueLesDatesPrisesEtProposeDesDureesPlusAvantageuses() throws Exception {
        LocalDate j = LocalDate.now();
        mvc.perform(post("/api/reservations").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"clientId":1,"vehiculeId":%d,"agenceRetraitId":1,
                                 "dateDebut":"%s","dateFin":"%s","prixJournalier":100}
                                """.formatted(VEHICULE, j.plusDays(10), j.plusDays(12))))
                .andExpect(status().isCreated());

        // Fenêtre J+5 -> J+20, 5 jours : départs possibles J+5 ... J+16 (12 dates).
        // Les départs J+6 ... J+12 chevauchent la réservation existante -> 5 dates disponibles.
        mvc.perform(calendrier(j.plusDays(5), j.plusDays(20), 5))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.offres.length()").value(12))
                .andExpect(jsonPath("$.nombreDatesDisponibles").value(5))
                .andExpect(jsonPath("$.offres[0].disponible").value(true))
                .andExpect(jsonPath("$.offres[0].montantTotal").value(500.0))
                .andExpect(jsonPath("$.offres[1].disponible").value(false))
                .andExpect(jsonPath("$.offres[1].motifIndisponibilite").value("DEJA_RESERVE"))
                .andExpect(jsonPath("$.offres[1].montantTotal").doesNotExist())
                .andExpect(jsonPath("$.meilleureOffre.disponible").value(true))
                .andExpect(jsonPath("$.meilleureOffre.meilleureOffre").value(true))
                .andExpect(jsonPath("$.offres[?(@.meilleureOffre == true)]", hasSize(1)));

        // Après la réservation existante, le véhicule est libre : 7 jours (-5 %) et 14 jours (-10 %) sont suggérés
        mvc.perform(calendrier(j.plusDays(13), j.plusDays(30), 5))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.suggestionsDuree.length()").value(2))
                .andExpect(jsonPath("$.suggestionsDuree[0].dureeJours").value(7))
                .andExpect(jsonPath("$.suggestionsDuree[0].joursEnPlus").value(2))
                .andExpect(jsonPath("$.suggestionsDuree[0].prixMoyenParJour").value(95.0))
                .andExpect(jsonPath("$.suggestionsDuree[0].economieParJourPourcent").value(5.0))
                .andExpect(jsonPath("$.suggestionsDuree[1].dureeJours").value(14))
                .andExpect(jsonPath("$.suggestionsDuree[1].prixMoyenParJour").value(90.0))
                .andExpect(jsonPath("$.remisesDuree.length()").value(2))
                .andExpect(jsonPath("$.remisesDuree[0].joursMinimum").value(7))
                .andExpect(jsonPath("$.remisesDuree[0].pourcent").value(5))
                .andExpect(jsonPath("$.remisesDuree[1].pourcent").value(10));
    }

    @Test
    void parametresInvalidesRenvoient400() throws Exception {
        LocalDate j = LocalDate.now();
        mvc.perform(calendrier(j.plusDays(1), j.plusDays(10), 0)).andExpect(status().isBadRequest());
        mvc.perform(calendrier(j.plusDays(1), j.plusDays(3), 5)).andExpect(status().isBadRequest());
        mvc.perform(calendrier(j.plusDays(1), j.plusDays(200), 5)).andExpect(status().isBadRequest());
    }

    private static MockHttpServletRequestBuilder calendrier(LocalDate debut, LocalDate fin, int duree) {
        return get("/api/reservations/calendrier-prix")
                .param("vehiculeId", String.valueOf(VEHICULE))
                .param("debutFenetre", debut.toString())
                .param("finFenetre", fin.toString())
                .param("duree", String.valueOf(duree))
                .param("prixJournalier", "100")
                .param("agenceRetrait", "1");
    }
}
