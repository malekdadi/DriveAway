package com.driveaway.reservation;

import com.driveaway.reservation.client.VehiculeClient;
import com.driveaway.reservation.config.RabbitMQConfig;
import com.driveaway.reservation.model.Reservation;
import com.driveaway.reservation.model.StatutReservation;
import com.driveaway.reservation.repository.ReservationRepository;
import com.driveaway.reservation.service.ContratService;
import com.driveaway.reservation.service.ReservationService;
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
import org.springframework.test.web.servlet.ResultActions;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.hasItem;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Événements RabbitMQ (confirmée, annulée, rappel, retard) et endpoints du tableau de bord, sur H2.
 * RabbitTemplate est simulé : on vérifie la clé de routage et le contenu JSON envoyé sur l'exchange.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class EvenementsEtStatistiquesIntegrationTest {

    @Autowired
    MockMvc mvc;
    @Autowired
    ObjectMapper json;
    @Autowired
    ReservationService reservationService;
    @Autowired
    ContratService contratService;
    @Autowired
    ReservationRepository reservationRepository;

    @MockBean
    VehiculeClient vehiculeClient;
    @MockBean
    RabbitTemplate rabbitTemplate;

    @Test
    void confirmationRappelEtAnnulationPublientLeursEvenements() throws Exception {
        LocalDate demain = LocalDate.now().plusDays(1);
        long id = creerReservation(901, demain, demain.plusDays(2));

        mvc.perform(patch("/api/reservations/{id}/confirmation", id)).andExpect(status().isOk());
        verifierEvenement(RabbitMQConfig.RESERVATION_CONFIRMEE, "\"reservationId\":" + id + ",");

        // Tâche planifiée de 8 h : la réservation commence demain -> rappel
        assertThat(reservationService.envoyerRappelsVeilleDepart()).isGreaterThanOrEqualTo(1);
        verifierEvenement(RabbitMQConfig.RESERVATION_RAPPEL, "\"reservationId\":" + id + ",");

        mvc.perform(patch("/api/reservations/{id}/annulation", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.motifAnnulation").value("CLIENT"));
        verifierEvenement(RabbitMQConfig.RESERVATION_ANNULEE, "\"motif\":\"CLIENT\"");
    }

    @Test
    void contratEnRetardPuisStatistiques() throws Exception {
        long vehiculeId = 902;
        LocalDate debut = LocalDate.now().minusDays(10);
        LocalDate finPrevue = LocalDate.now().minusDays(5);
        // Location commencée il y a 10 jours : l'API refuse une date de début passée, on l'insère donc en base
        Reservation passee = new Reservation();
        passee.setClientId(1L);
        passee.setVehiculeId(vehiculeId);
        passee.setAgenceRetraitId(1L);
        passee.setAgenceRetourId(1L);
        passee.setDateDebut(debut);
        passee.setDateFin(finPrevue);
        passee.setPrixJournalier(new BigDecimal("100.00"));
        passee.setMontantEstime(new BigDecimal("600.00"));
        passee.setStatut(StatutReservation.CONFIRMEE);
        long reservationId = reservationRepository.save(passee).getIdReservation();

        long contratId = idDe(mvc.perform(post("/api/reservations/contrats").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reservationId\":%d,\"caution\":500}".formatted(reservationId)))
                .andExpect(status().isCreated()), "idContrat");
        signer(contratId);
        mvc.perform(patch("/api/reservations/contrats/{id}/depart", contratId).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dateDebutEffective\":\"%s\",\"kilometrageDepart\":10000}".formatted(debut)))
                .andExpect(status().isOk());

        // Tâche planifiée de 9 h : véhicule non rendu depuis 5 jours -> contrat.retard
        assertThat(contratService.signalerContratsEnRetard()).isGreaterThanOrEqualTo(1);
        verifierEvenement(RabbitMQConfig.CONTRAT_RETARD, "\"contratId\":" + contratId + ",");
        verifierEvenement(RabbitMQConfig.CONTRAT_RETARD, "\"joursRetard\":5,");

        // Retour aujourd'hui (5 jours de retard), puis lecture du tableau de bord
        LocalDate aujourdhui = LocalDate.now();
        mvc.perform(patch("/api/reservations/contrats/{id}/retour", contratId).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dateRetourEffective\":\"%s\",\"kilometrageRetour\":10500}".formatted(aujourdhui)))
                .andExpect(status().isOk());

        mvc.perform(get("/api/reservations/statistiques/resume")
                        .param("debut", debut.toString()).param("fin", aujourdhui.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.chiffreAffaires.nombreContrats", greaterThanOrEqualTo(1)))
                .andExpect(jsonPath("$.occupation.vehicules[*].vehiculeId", hasItem((int) vehiculeId)))
                .andExpect(jsonPath("$.top5VehiculesRentables.classement[*].vehiculeId", hasItem((int) vehiculeId)))
                .andExpect(jsonPath("$.dureeLocations.nombreRetoursEnRetard", greaterThanOrEqualTo(1)))
                .andExpect(jsonPath("$.annulations.parMotif.length()").value(3));

        mvc.perform(get("/api/reservations/statistiques/chiffre-affaires-mensuel")
                        .param("annee", String.valueOf(aujourdhui.getYear())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mois.length()").value(12))
                .andExpect(jsonPath("$.mois[%d].nombreContrats".formatted(aujourdhui.getMonthValue() - 1),
                        greaterThanOrEqualTo(1)));
    }

    @Test
    void reservationQuiCommenceDansLePasseRefusee() throws Exception {
        LocalDate hier = LocalDate.now().minusDays(1);
        mvc.perform(post("/api/reservations").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"clientId":1,"vehiculeId":903,"agenceRetraitId":1,
                                 "dateDebut":"%s","dateFin":"%s","prixJournalier":100}
                                """.formatted(hier, hier.plusDays(3))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("déjà passée")));
    }

    @Test
    void tauxOccupationGlobalCalculeSurTouteLaFlotte() throws Exception {
        // vehicule-service connaît 4 véhicules ; seul le 904 est loué, 2 jours sur 4 -> 2 / 16 = 12,5 % (au plus)
        org.mockito.Mockito.when(vehiculeClient.listerVehicules()).thenReturn(java.util.List.of(
                vehicule(904), vehicule(905), vehicule(906), vehicule(907)));
        LocalDate debut = LocalDate.now().plusDays(200);
        long id = creerReservation(904, debut, debut.plusDays(1));
        mvc.perform(patch("/api/reservations/{id}/confirmation", id)).andExpect(status().isOk());

        mvc.perform(get("/api/reservations/statistiques/occupation")
                        .param("debut", debut.toString()).param("fin", debut.plusDays(3).toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nombreVehiculesFlotte", greaterThanOrEqualTo(4)))
                .andExpect(jsonPath("$.vehicules[?(@.vehiculeId == 904)].tauxOccupation").value(50.0));
    }

    private static com.driveaway.reservation.client.VehiculeDto vehicule(long id) {
        return new com.driveaway.reservation.client.VehiculeDto(id, "TU-" + id, "M", "M", 0, "DISPONIBLE", null);
    }

    @Test
    void periodeInvalideRenvoie400() throws Exception {
        mvc.perform(get("/api/reservations/statistiques/occupation")
                        .param("debut", "2026-12-31").param("fin", "2026-12-01"))
                .andExpect(status().isBadRequest());
    }

    private void verifierEvenement(String cleRoutage, String extraitJson) {
        verify(rabbitTemplate).convertAndSend(eq(RabbitMQConfig.EXCHANGE_EVENEMENTS), eq(cleRoutage),
                contains(extraitJson), any(MessagePostProcessor.class));
    }

    private long creerReservation(long vehiculeId, LocalDate debut, LocalDate fin) throws Exception {
        return idDe(mvc.perform(post("/api/reservations").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"clientId":1,"vehiculeId":%d,"agenceRetraitId":1,
                                 "dateDebut":"%s","dateFin":"%s","prixJournalier":100}
                                """.formatted(vehiculeId, debut, fin)))
                .andExpect(status().isCreated()), "idReservation");
    }

    private long idDe(ResultActions res, String champ) throws Exception {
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
