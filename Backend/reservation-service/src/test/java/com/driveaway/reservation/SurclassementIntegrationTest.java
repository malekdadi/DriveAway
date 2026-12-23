package com.driveaway.reservation;

import com.driveaway.reservation.client.VehiculeClient;
import com.driveaway.reservation.client.VehiculeDto;
import com.driveaway.reservation.client.VehiculeDto.Categorie;
import com.driveaway.reservation.config.RabbitMQConfig;
import com.driveaway.reservation.model.Reservation;
import com.driveaway.reservation.model.StatutReservation;
import com.driveaway.reservation.repository.ReservationRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.MessagePostProcessor;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Pas de @Transactional : l'événement reservation.surclassee n'est publié qu'après le commit,
 * comme en production. Chaque test nettoie ses réservations (véhicules 7001 à 7004).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SurclassementIntegrationTest {

    // Flotte simulée (ids propres à ce test pour ne pas croiser les autres)
    private static final VehiculeDto CLIO_EN_PANNE = v(7001, "Citadine", "EN_MAINTENANCE", 15000);
    private static final VehiculeDto CLIO_LIBRE = v(7002, "Citadine", "DISPONIBLE", 20000);
    private static final VehiculeDto GOLF = v(7003, "Compacte", "DISPONIBLE", 5000);
    private static final VehiculeDto X5 = v(7004, "SUV", "DISPONIBLE", 1000);

    @Autowired
    MockMvc mvc;
    @Autowired
    ReservationRepository reservationRepository;
    @MockBean
    VehiculeClient vehiculeClient;
    @MockBean
    RabbitTemplate rabbitTemplate;

    private static VehiculeDto v(long id, String categorie, String statut, int km) {
        return new VehiculeDto(id, "TU-" + id, "Marque", "Modele", km, statut, new Categorie(1L, categorie));
    }

    @BeforeEach
    void flotte() {
        when(vehiculeClient.listerVehicules()).thenReturn(List.of(CLIO_EN_PANNE, CLIO_LIBRE, GOLF, X5));
    }

    @AfterEach
    void nettoyer() {
        reservationRepository.deleteAll(reservationRepository.findAll().stream()
                .filter(r -> r.getVehiculeId() >= 7001 && r.getVehiculeId() <= 7004).toList());
    }

    private Reservation reservation(long vehiculeId, int debutDansJours, int finDansJours, StatutReservation statut) {
        Reservation r = new Reservation();
        r.setClientId(1L);
        r.setVehiculeId(vehiculeId);
        r.setAgenceRetraitId(1L);
        r.setAgenceRetourId(1L);
        r.setDateDebut(LocalDate.now().plusDays(debutDansJours));
        r.setDateFin(LocalDate.now().plusDays(finDansJours));
        r.setPrixJournalier(new BigDecimal("100.00"));
        r.setMontantEstime(new BigDecimal("400.00"));
        r.setStatut(statut);
        return reservationRepository.save(r);
    }

    @Test
    void vehiculeEnPanneRemplaceParUnModeleEquivalentAuMemePrix() throws Exception {
        Reservation r = reservation(7001, 10, 13, StatutReservation.CONFIRMEE);

        mvc.perform(post("/api/reservations/{id}/surclassement", r.getIdReservation()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("EQUIVALENT"))
                .andExpect(jsonPath("$.motif").value("PANNE"))
                .andExpect(jsonPath("$.ancienVehicule.idVehicule").value(7001))
                .andExpect(jsonPath("$.nouveauVehicule.idVehicule").value(7002))
                .andExpect(jsonPath("$.montantEstime").value(400.00));

        Reservation apres = reservationRepository.findById(r.getIdReservation()).orElseThrow();
        assertThat(apres.getVehiculeId()).isEqualTo(7002L);
        assertThat(apres.getVehiculeIdInitial()).isEqualTo(7001L);
        assertThat(apres.getMontantEstime()).isEqualByComparingTo("400.00");
        verify(rabbitTemplate).convertAndSend(eq(RabbitMQConfig.EXCHANGE_EVENEMENTS),
                eq(RabbitMQConfig.RESERVATION_SURCLASSEE),
                argThat((Object json) -> json.toString().contains("\"nouveauVehiculeId\":7002")),
                any(MessagePostProcessor.class));
    }

    @Test
    void siLaMemeCategorieEstDejaReserveeSurclassementVersLaCategorieSuperieure() throws Exception {
        reservation(7002, 11, 15, StatutReservation.CONFIRMEE); // la Clio libre est prise sur la période
        Reservation r = reservation(7001, 10, 13, StatutReservation.EN_ATTENTE);

        mvc.perform(post("/api/reservations/{id}/surclassement", r.getIdReservation())
                        .param("motif", "RETARD_RESTITUTION"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("SURCLASSEMENT"))
                .andExpect(jsonPath("$.nouveauVehicule.idVehicule").value(7003))
                .andExpect(jsonPath("$.nouveauVehicule.categorie").value("Compacte"))
                .andExpect(jsonPath("$.message").value(containsString("même prix")));
    }

    @Test
    void aucunVehiculeDisponibleDonne409() throws Exception {
        reservation(7002, 10, 13, StatutReservation.CONFIRMEE);
        reservation(7003, 10, 13, StatutReservation.CONFIRMEE);
        reservation(7004, 10, 13, StatutReservation.CONFIRMEE);
        Reservation r = reservation(7001, 10, 13, StatutReservation.CONFIRMEE);

        mvc.perform(post("/api/reservations/{id}/surclassement", r.getIdReservation()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(containsString("Aucun véhicule")));
    }

    @Test
    void uneReservationAnnuleeNePeutPasEtreSurclassee() throws Exception {
        Reservation r = reservation(7001, 10, 13, StatutReservation.ANNULEE);

        mvc.perform(post("/api/reservations/{id}/surclassement", r.getIdReservation()))
                .andExpect(status().isConflict());
    }

    @Test
    void vehiculeServiceArreteDonne503() throws Exception {
        when(vehiculeClient.listerVehicules()).thenReturn(null); // ce que renvoie le fallback
        Reservation r = reservation(7001, 10, 13, StatutReservation.CONFIRMEE);

        mvc.perform(post("/api/reservations/{id}/surclassement", r.getIdReservation()))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void leControleAutomatiqueReaffecteLesDepartsProchesSurUnVehiculeEnMaintenance() throws Exception {
        Reservation proche = reservation(7001, 2, 4, StatutReservation.CONFIRMEE);
        Reservation lointaine = reservation(7001, 20, 22, StatutReservation.CONFIRMEE); // hors horizon (3 jours)

        mvc.perform(post("/api/reservations/surclassement/controle"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reservationsReaffectees").value(1));

        assertThat(reservationRepository.findById(proche.getIdReservation()).orElseThrow().getVehiculeId())
                .isEqualTo(7002L);
        assertThat(reservationRepository.findById(lointaine.getIdReservation()).orElseThrow().getVehiculeId())
                .isEqualTo(7001L);
        verify(rabbitTemplate).convertAndSend(eq(RabbitMQConfig.EXCHANGE_EVENEMENTS),
                eq(RabbitMQConfig.RESERVATION_SURCLASSEE), anyString(), any(MessagePostProcessor.class));
    }
}
