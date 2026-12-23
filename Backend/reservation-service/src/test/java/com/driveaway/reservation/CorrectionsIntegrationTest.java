package com.driveaway.reservation;

import com.driveaway.reservation.client.VehiculeClient;
import com.driveaway.reservation.client.VehiculeDto;
import com.driveaway.reservation.client.VehiculeDto.Categorie;
import com.driveaway.reservation.dto.ReservationRequest;
import com.driveaway.reservation.exception.ConflictException;
import com.driveaway.reservation.model.DemandeAttente;
import com.driveaway.reservation.model.Reservation;
import com.driveaway.reservation.model.StatutDemandeAttente;
import com.driveaway.reservation.model.StatutReservation;
import com.driveaway.reservation.repository.DemandeAttenteRepository;
import com.driveaway.reservation.repository.ReservationRepository;
import com.driveaway.reservation.service.ReservationService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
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
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Corrections de l'analyse du 21/12/2026 : cohérence réservation / contrat, liste d'attente, concurrence, OTP.
 * Pas de @Transactional (les effets "après commit" doivent se produire). Véhicules 6001 à 6099 réservés à ce test.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class CorrectionsIntegrationTest {

    @Autowired
    MockMvc mvc;
    @Autowired
    ObjectMapper json;
    @Autowired
    ReservationRepository reservationRepository;
    @Autowired
    DemandeAttenteRepository demandeRepository;
    @Autowired
    ReservationService reservationService;
    @MockBean
    VehiculeClient vehiculeClient;
    @MockBean
    RabbitTemplate rabbitTemplate;

    private static final LocalDate J = LocalDate.now();

    @AfterEach
    void nettoyerListeAttente() {
        demandeRepository.deleteAll(demandeRepository.findAll().stream()
                .filter(d -> d.getVehiculeId() >= 6001 && d.getVehiculeId() < 6100).toList());
    }

    // ---------- Réservation / contrat ----------

    @Test
    void annulerUneReservationAvecContratEstRefuse_ilFautResilierLeContrat() throws Exception {
        long reservationId = reservationConfirmee(6001, J.plusDays(5), J.plusDays(7));
        long contratId = contrat(reservationId);

        mvc.perform(patch("/api/reservations/{id}/annulation", reservationId))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(containsString("résiliez le contrat")));

        mvc.perform(patch("/api/reservations/contrats/{id}/resiliation", contratId)).andExpect(status().isOk());
        assertThat(reservationRepository.findById(reservationId).orElseThrow().getStatut())
                .isEqualTo(StatutReservation.ANNULEE);
    }

    @Test
    void modifierUneReservationMetAJourSonContratNonSigne() throws Exception {
        long reservationId = reservationConfirmee(6002, J.plusDays(5), J.plusDays(7));   // 3 jours = 300
        long contratId = contrat(reservationId);

        mvc.perform(put("/api/reservations/{id}", reservationId).contentType(MediaType.APPLICATION_JSON)
                        .content(corps(6002, J.plusDays(5), J.plusDays(9))))                    // 5 jours = 500
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.montantEstime").value(500.0));

        mvc.perform(get("/api/reservations/contrats/{id}", contratId))
                .andExpect(jsonPath("$.dateFinPrevue").value(J.plusDays(9).toString()))
                .andExpect(jsonPath("$.montantTotal").value(500.0));
    }

    @Test
    void apresLeDepart_resiliationEtSuppressionRefusees_leRetourClotLeContrat() throws Exception {
        long reservationId = reservationConfirmee(6003, J, J.plusDays(2));
        long contratId = contrat(reservationId);
        signer(contratId);
        mvc.perform(patch("/api/reservations/contrats/{id}/depart", contratId).contentType(MediaType.APPLICATION_JSON)
                .content("{\"kilometrageDepart\":1000}")).andExpect(status().isOk());

        mvc.perform(patch("/api/reservations/contrats/{id}/resiliation", contratId))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(containsString("enregistrez son retour")));

        mvc.perform(patch("/api/reservations/contrats/{id}/retour", contratId).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"kilometrageRetour\":1100}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("TERMINE"));

        // Contrat signé : conservé pour la vérification par QR code
        mvc.perform(delete("/api/reservations/contrats/{id}", contratId))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(containsString("signé")));
    }

    @Test
    void laResiliationLibereLeVehiculePourLaListeDAttente() throws Exception {
        long reservationId = reservationConfirmee(6004, J.plusDays(20), J.plusDays(22));
        long contratId = contrat(reservationId);
        long demandeId = json.readTree(mvc.perform(post("/api/reservations/attente")
                        .contentType(MediaType.APPLICATION_JSON).content(corps(6004, J.plusDays(20), J.plusDays(22))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("idDemande").asLong();

        mvc.perform(patch("/api/reservations/contrats/{id}/resiliation", contratId)).andExpect(status().isOk());

        assertThat(demandeRepository.findById(demandeId).orElseThrow().getStatut())
                .isEqualTo(StatutDemandeAttente.OFFRE_ENVOYEE);
    }

    // ---------- Offres de liste d'attente ----------

    @Test
    void leSurclassementNAttribuePasUnVehiculeBloqueParUneOffre() throws Exception {
        when(vehiculeClient.listerVehicules()).thenReturn(List.of(
                v(6010, "Citadine", "EN_MAINTENANCE"), v(6011, "Citadine", "DISPONIBLE"), v(6012, "Compacte", "DISPONIBLE")));
        Reservation r = reservationEnBase(6010, J.plusDays(10), J.plusDays(13));
        offreEnCours(6011, J.plusDays(11), J.plusDays(12));   // la Citadine libre est promise à un client

        mvc.perform(post("/api/reservations/{id}/surclassement", r.getIdReservation()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nouveauVehicule.idVehicule").value(6012));
    }

    @Test
    void leCalendrierDesPrixMarqueLesDatesBloqueesParUneOffre() throws Exception {
        offreEnCours(6020, J.plusDays(10), J.plusDays(12));

        mvc.perform(get("/api/reservations/calendrier-prix")
                        .param("vehiculeId", "6020")
                        .param("debutFenetre", J.plusDays(8).toString())
                        .param("finFenetre", J.plusDays(14).toString())
                        .param("duree", "1")
                        .param("prixJournalier", "100")
                        .param("agenceRetrait", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nombreDatesDisponibles").value(4))   // J+8, 9, 13, 14
                .andExpect(jsonPath("$.offres[2].motifIndisponibilite").value("OFFRE_LISTE_ATTENTE"));
    }

    // ---------- Signature ----------

    @Test
    void unNouveauCodeOtpNePeutPasEtreDemandeAussitot() throws Exception {
        long contratId = contrat(reservationConfirmee(6030, J.plusDays(3), J.plusDays(4)));
        mvc.perform(post("/api/reservations/contrats/{id}/signature/code", contratId)).andExpect(status().isOk());
        mvc.perform(post("/api/reservations/contrats/{id}/signature/code", contratId))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(containsString("attendez")));
    }

    // ---------- Concurrence ----------

    @Test
    void huitReservationsSimultaneesDuMemeVehicule_uneSeuleReussit() throws Exception {
        long vehiculeId = 6040;
        int nbClients = 8;
        CountDownLatch depart = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(nbClients);
        List<Future<Boolean>> resultats = new ArrayList<>();
        for (int i = 0; i < nbClients; i++) {
            long clientId = 100 + i;
            Callable<Boolean> tentative = () -> {
                depart.await();
                try {
                    reservationService.creer(new ReservationRequest(clientId, vehiculeId, 1L, 1L,
                            J.plusDays(40), J.plusDays(42), new BigDecimal("100")));
                    return true;
                } catch (ConflictException dejaReserve) {
                    return false;
                }
            };
            resultats.add(pool.submit(tentative));
        }
        depart.countDown();
        int reussies = 0;
        for (Future<Boolean> f : resultats) {
            if (f.get()) {
                reussies++;
            }
        }
        pool.shutdown();

        assertThat(reussies).isEqualTo(1);
        assertThat(reservationRepository.findAll().stream()
                .filter(r -> r.getVehiculeId() == vehiculeId && r.getStatut() == StatutReservation.EN_ATTENTE))
                .hasSize(1);
    }

    // ---------- Helpers ----------

    private String corps(long vehiculeId, LocalDate debut, LocalDate fin) {
        return """
                {"clientId":1,"vehiculeId":%d,"agenceRetraitId":1,
                 "dateDebut":"%s","dateFin":"%s","prixJournalier":100}""".formatted(vehiculeId, debut, fin);
    }

    private long reservationConfirmee(long vehiculeId, LocalDate debut, LocalDate fin) throws Exception {
        long id = json.readTree(mvc.perform(post("/api/reservations").contentType(MediaType.APPLICATION_JSON)
                        .content(corps(vehiculeId, debut, fin)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("idReservation").asLong();
        mvc.perform(patch("/api/reservations/{id}/confirmation", id)).andExpect(status().isOk());
        return id;
    }

    private long contrat(long reservationId) throws Exception {
        return json.readTree(mvc.perform(post("/api/reservations/contrats").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reservationId\":%d,\"caution\":500}".formatted(reservationId)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("idContrat").asLong();
    }

    private void signer(long contratId) throws Exception {
        String code = json.readTree(mvc.perform(post("/api/reservations/contrats/{id}/signature/code", contratId))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).get("codeDemo").asText();
        mvc.perform(post("/api/reservations/contrats/{id}/signature", contratId).contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"%s\"}".formatted(code))).andExpect(status().isOk());
    }

    private Reservation reservationEnBase(long vehiculeId, LocalDate debut, LocalDate fin) {
        Reservation r = new Reservation();
        r.setClientId(1L);
        r.setVehiculeId(vehiculeId);
        r.setAgenceRetraitId(1L);
        r.setAgenceRetourId(1L);
        r.setDateDebut(debut);
        r.setDateFin(fin);
        r.setPrixJournalier(new BigDecimal("100.00"));
        r.setMontantEstime(new BigDecimal("400.00"));
        r.setStatut(StatutReservation.CONFIRMEE);
        return reservationRepository.save(r);
    }

    private void offreEnCours(long vehiculeId, LocalDate debut, LocalDate fin) {
        DemandeAttente d = new DemandeAttente();
        d.setClientId(2L);
        d.setVehiculeId(vehiculeId);
        d.setAgenceRetraitId(1L);
        d.setAgenceRetourId(1L);
        d.setDateDebut(debut);
        d.setDateFin(fin);
        d.setPrixJournalier(new BigDecimal("100.00"));
        d.setStatut(StatutDemandeAttente.OFFRE_ENVOYEE);
        d.setDateOffre(LocalDateTime.now());
        d.setOffreExpireA(LocalDateTime.now().plusHours(2));
        demandeRepository.save(d);
    }

    private static VehiculeDto v(long id, String categorie, String statut) {
        return new VehiculeDto(id, "TU-" + id, "Marque", "Modele", 1000, statut, new Categorie(1L, categorie));
    }
}
