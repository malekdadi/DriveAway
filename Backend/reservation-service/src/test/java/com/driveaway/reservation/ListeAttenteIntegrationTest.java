package com.driveaway.reservation;

import com.driveaway.reservation.client.VehiculeClient;
import com.driveaway.reservation.config.RabbitMQConfig;
import com.driveaway.reservation.model.DemandeAttente;
import com.driveaway.reservation.model.Reservation;
import com.driveaway.reservation.model.StatutDemandeAttente;
import com.driveaway.reservation.model.StatutReservation;
import com.driveaway.reservation.repository.DemandeAttenteRepository;
import com.driveaway.reservation.repository.ReservationRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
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
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Pas de @Transactional ici : l'offre est déclenchée APRÈS la validation de l'annulation en base,
 * comme en production. Chaque test utilise son propre véhicule et nettoie derrière lui.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ListeAttenteIntegrationTest {

    private static final LocalDate DEBUT = LocalDate.now().plusDays(30);
    private static final LocalDate FIN = LocalDate.now().plusDays(33);

    @Autowired
    MockMvc mvc;
    @Autowired
    ObjectMapper json;
    @Autowired
    ReservationRepository reservationRepository;
    @Autowired
    DemandeAttenteRepository demandeRepository;
    @MockBean
    VehiculeClient vehiculeClient;
    @MockBean
    RabbitTemplate rabbitTemplate;

    @AfterEach
    void nettoyer() {
        demandeRepository.deleteAll(demandeRepository.findAll().stream()
                .filter(d -> d.getVehiculeId() >= 8000 && d.getVehiculeId() < 9000).toList());
        reservationRepository.deleteAll(reservationRepository.findAll().stream()
                .filter(r -> r.getVehiculeId() >= 8000 && r.getVehiculeId() < 9000).toList());
    }

    private Reservation reservationExistante(long vehiculeId) {
        Reservation r = new Reservation();
        r.setClientId(1L);
        r.setVehiculeId(vehiculeId);
        r.setAgenceRetraitId(1L);
        r.setAgenceRetourId(1L);
        r.setDateDebut(DEBUT);
        r.setDateFin(FIN);
        r.setPrixJournalier(new BigDecimal("100.00"));
        r.setMontantEstime(new BigDecimal("400.00"));
        r.setStatut(StatutReservation.CONFIRMEE);
        return reservationRepository.save(r);
    }

    private String corps(long clientId, long vehiculeId) {
        return """
                {"clientId":%d,"vehiculeId":%d,"agenceRetraitId":1,"agenceRetourId":1,
                 "dateDebut":"%s","dateFin":"%s","prixJournalier":100}""".formatted(clientId, vehiculeId, DEBUT, FIN);
    }

    private long inscrire(long clientId, long vehiculeId, int positionAttendue) throws Exception {
        String reponse = mvc.perform(post("/api/reservations/attente")
                        .contentType(MediaType.APPLICATION_JSON).content(corps(clientId, vehiculeId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.statut").value("EN_ATTENTE"))
                .andExpect(jsonPath("$.position").value(positionAttendue))
                .andReturn().getResponse().getContentAsString();
        return json.readTree(reponse).get("idDemande").asLong();
    }

    private StatutDemandeAttente statut(long demandeId) {
        return demandeRepository.findById(demandeId).orElseThrow().getStatut();
    }

    @Test
    void scenarioComplet_annulation_offreAuPremier_blocage_acceptation() throws Exception {
        Reservation existante = reservationExistante(8001);
        long premier = inscrire(2, 8001, 1);
        long second = inscrire(3, 8001, 2);

        // Une place se libère : le PREMIER inscrit reçoit l'offre, le second avance en position 1
        mvc.perform(patch("/api/reservations/{id}/annulation", existante.getIdReservation()))
                .andExpect(status().isOk());
        assertThat(statut(premier)).isEqualTo(StatutDemandeAttente.OFFRE_ENVOYEE);
        mvc.perform(get("/api/reservations/attente/{id}", second))
                .andExpect(jsonPath("$.statut").value("EN_ATTENTE"))
                .andExpect(jsonPath("$.position").value(1));
        verify(rabbitTemplate).convertAndSend(eq(RabbitMQConfig.EXCHANGE_EVENEMENTS), eq(RabbitMQConfig.ATTENTE_OFFRE),
                argThat((Object m) -> m.toString().contains("\"demandeId\":" + premier)), any(MessagePostProcessor.class));

        // Pendant l'offre, personne d'autre ne peut réserver le véhicule directement
        mvc.perform(post("/api/reservations").contentType(MediaType.APPLICATION_JSON).content(corps(9, 8001)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(containsString("liste d'attente")));

        // Le premier accepte : sa réservation est créée
        mvc.perform(post("/api/reservations/attente/{id}/accepter", premier))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("ACCEPTEE"))
                .andExpect(jsonPath("$.reservationId").isNumber());
        Long reservationId = demandeRepository.findById(premier).orElseThrow().getReservationId();
        Reservation creee = reservationRepository.findById(reservationId).orElseThrow();
        assertThat(creee.getClientId()).isEqualTo(2L);
        assertThat(creee.getVehiculeId()).isEqualTo(8001L);
        assertThat(creee.getStatut()).isEqualTo(StatutReservation.EN_ATTENTE);
        assertThat(statut(second)).isEqualTo(StatutDemandeAttente.EN_ATTENTE); // toujours en file
    }

    @Test
    void refuserPasseLOffreAuSuivant() throws Exception {
        Reservation existante = reservationExistante(8002);
        long premier = inscrire(2, 8002, 1);
        long second = inscrire(3, 8002, 2);
        mvc.perform(patch("/api/reservations/{id}/annulation", existante.getIdReservation()));

        mvc.perform(post("/api/reservations/attente/{id}/refuser", premier))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("REFUSEE"));

        assertThat(statut(second)).isEqualTo(StatutDemandeAttente.OFFRE_ENVOYEE);
    }

    @Test
    void uneOffreSansReponseExpireEtPasseAuSuivant() throws Exception {
        Reservation existante = reservationExistante(8003);
        long premier = inscrire(2, 8003, 1);
        long second = inscrire(3, 8003, 2);
        mvc.perform(patch("/api/reservations/{id}/annulation", existante.getIdReservation()));

        // On simule les 2 h écoulées
        DemandeAttente offre = demandeRepository.findById(premier).orElseThrow();
        offre.setOffreExpireA(LocalDateTime.now().minusMinutes(1));
        demandeRepository.save(offre);

        mvc.perform(post("/api/reservations/attente/{id}/accepter", premier))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(containsString("expiré")));
        mvc.perform(post("/api/reservations/attente/traitement"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.offresExpirees").value(1))
                .andExpect(jsonPath("$.offresEnvoyees").value(1));

        assertThat(statut(premier)).isEqualTo(StatutDemandeAttente.EXPIREE);
        assertThat(statut(second)).isEqualTo(StatutDemandeAttente.OFFRE_ENVOYEE);
    }

    @Test
    void inscriptionRefuseeSiLeVehiculeEstLibreOuEnDoublon() throws Exception {
        mvc.perform(post("/api/reservations/attente").contentType(MediaType.APPLICATION_JSON).content(corps(2, 8004)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(containsString("réservez-le directement")));

        reservationExistante(8004);
        inscrire(2, 8004, 1);
        mvc.perform(post("/api/reservations/attente").contentType(MediaType.APPLICATION_JSON).content(corps(2, 8004)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(containsString("déjà dans la liste d'attente")));
    }

    @Test
    void quitterLaFileAvecUneOffreLaPasseAuSuivant() throws Exception {
        Reservation existante = reservationExistante(8005);
        long premier = inscrire(2, 8005, 1);
        long second = inscrire(3, 8005, 2);
        mvc.perform(patch("/api/reservations/{id}/annulation", existante.getIdReservation()));

        mvc.perform(delete("/api/reservations/attente/{id}", premier))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("ANNULEE"));

        assertThat(statut(second)).isEqualTo(StatutDemandeAttente.OFFRE_ENVOYEE);
        List<DemandeAttente> offres = demandeRepository.findAll().stream()
                .filter(d -> d.getVehiculeId() == 8005 && d.getStatut() == StatutDemandeAttente.OFFRE_ENVOYEE).toList();
        assertThat(offres).hasSize(1); // jamais deux offres pour la même place
    }
}
