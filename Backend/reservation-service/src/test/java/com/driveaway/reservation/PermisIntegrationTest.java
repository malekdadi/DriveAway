package com.driveaway.reservation;

import com.driveaway.reservation.client.UserClient;
import com.driveaway.reservation.client.VehiculeClient;
import com.driveaway.reservation.exception.ConflictException;
import com.driveaway.reservation.ia.LecteurPermis;
import com.driveaway.reservation.ia.LecturePermisImpossibleException;
import com.driveaway.reservation.ia.PermisLu;
import com.driveaway.reservation.model.Reservation;
import com.driveaway.reservation.model.StatutReservation;
import com.driveaway.reservation.repository.ReservationRepository;
import com.driveaway.reservation.service.VerificationPermisService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Vérification du permis : l'IA est simulée (aucun appel à Claude pendant les tests).
 * Le départ sans permis VALIDE est interdit dans ce test (permis-obligatoire-avant-depart=true).
 * Véhicules 6101 à 6199 réservés à ce test.
 */
@SpringBootTest(properties = "driveaway.ia.permis-obligatoire-avant-depart=true")
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PermisIntegrationTest {

    @Autowired
    MockMvc mvc;
    @Autowired
    ReservationRepository reservationRepository;
    @Autowired
    VerificationPermisService verificationPermisService;

    @MockBean
    LecteurPermis lecteurPermis;
    @MockBean
    UserClient userClient;
    @MockBean
    VehiculeClient vehiculeClient;
    @MockBean
    RabbitTemplate rabbitTemplate;

    static final MockMultipartFile PHOTO =
            new MockMultipartFile("image", "permis.jpg", "image/jpeg", new byte[]{1, 2, 3});

    @BeforeEach
    void client() {
        when(userClient.getUser(any())).thenReturn(Map.of("id", 1, "prenom", "Sami", "nom", "Ben Salah"));
    }

    private Reservation reservation(long vehiculeId) {
        Reservation r = new Reservation();
        r.setClientId(1L);
        r.setVehiculeId(vehiculeId);
        r.setAgenceRetraitId(1L);
        r.setAgenceRetourId(1L);
        r.setDateDebut(LocalDate.now().plusDays(10));
        r.setDateFin(LocalDate.now().plusDays(14));
        r.setPrixJournalier(new BigDecimal("100.00"));
        r.setMontantEstime(new BigDecimal("500.00"));
        r.setStatut(StatutReservation.EN_ATTENTE);
        return reservationRepository.save(r);
    }

    private static PermisLu permis(String nom, String naissance, String expiration) {
        return new PermisLu(true, nom, naissance, "2015-01-10", expiration, "12/345678", List.of("B"), "");
    }

    private ResultActions envoyer(Reservation r, MockMultipartFile photo, String conducteur) throws Exception {
        var requete = multipart("/api/reservations/" + r.getIdReservation() + "/permis").file(photo);
        if (conducteur != null) {
            requete.param("conducteur", conducteur);
        }
        return mvc.perform(requete);
    }

    @Test
    void permisDuClientValide_puisHistorique_etDepartAutorise() throws Exception {
        Reservation r = reservation(6101);
        when(lecteurPermis.lire(any(), anyString())).thenReturn(permis("BEN SALAH SAMI", "1995-06-01", "2035-01-01"));

        assertThatThrownBy(() -> verificationPermisService.exigerPermisClientValide(r.getIdReservation()))
                .isInstanceOf(ConflictException.class);

        envoyer(r, PHOTO, null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.statut").value("VALIDE"))
                .andExpect(jsonPath("$.conducteur").doesNotExist())
                .andExpect(jsonPath("$.nomLu").value("BEN SALAH SAMI"))
                .andExpect(jsonPath("$.dateExpirationLue").value("2035-01-01"))
                .andExpect(jsonPath("$.motifs").isEmpty());

        mvc.perform(get("/api/reservations/" + r.getIdReservation() + "/permis"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
        assertThatCode(() -> verificationPermisService.exigerPermisClientValide(r.getIdReservation()))
                .doesNotThrowAnyException();
    }

    @Test
    void permisExpirePendantLaLocation_refuseAvecLaRaison() throws Exception {
        Reservation r = reservation(6102);
        String expiration = LocalDate.now().plusDays(12).toString();
        when(lecteurPermis.lire(any(), anyString())).thenReturn(permis("Sami Ben Salah", "1995-06-01", expiration));

        envoyer(r, PHOTO, null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.statut").value("REFUSE"))
                .andExpect(jsonPath("$.motifs[0]").value(containsString("expire le " + expiration)));
    }

    @Test
    void conducteurSupplementaire_comparéAuConducteurDéclaré() throws Exception {
        Reservation r = reservation(6103);
        mvc.perform(put("/api/reservations/" + r.getIdReservation() + "/options")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"options\":[{\"code\":\"CONDUCTEUR_SUPPLEMENTAIRE\",\"conducteurs\":"
                                + "[{\"nomComplet\":\"Lina Trabelsi\",\"dateNaissance\":\"1990-04-02\"}]}]}"))
                .andExpect(status().isOk());

        // Date de naissance lue différente de celle déclarée
        when(lecteurPermis.lire(any(), anyString())).thenReturn(permis("TRABELSI Lina", "1991-04-02", "2035-01-01"));
        envoyer(r, PHOTO, "lina trabelsi")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.statut").value("REFUSE"))
                .andExpect(jsonPath("$.conducteur").value("lina trabelsi"))
                .andExpect(jsonPath("$.motifs[0]").value(containsString("différente de celle déclarée")));

        // Conducteur non déclaré dans les options
        envoyer(r, PHOTO, "Karim Inconnu").andExpect(status().isBadRequest());
    }

    @Test
    void iaIndisponible_503_rienEnregistre() throws Exception {
        Reservation r = reservation(6104);
        when(lecteurPermis.lire(any(), anyString()))
                .thenThrow(new LecturePermisImpossibleException("Service d'IA indisponible"));

        envoyer(r, PHOTO, null)
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.message").value(containsString("Réessayez")));
        mvc.perform(get("/api/reservations/" + r.getIdReservation() + "/permis"))
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void nomDuClientInconnu_503_sansAppelerLIa() throws Exception {
        Reservation r = reservation(6107);
        when(userClient.getUser(any())).thenReturn(null);
        envoyer(r, PHOTO, null).andExpect(status().isServiceUnavailable());
        verifyNoInteractions(lecteurPermis);
    }

    @Test
    void imageAbsenteOuFormatRefuse_400() throws Exception {
        Reservation r = reservation(6105);
        envoyer(r, new MockMultipartFile("image", "permis.pdf", "application/pdf", new byte[]{1}), null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("Format d'image")));
        mvc.perform(multipart("/api/reservations/" + r.getIdReservation() + "/permis"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void reservationAnnulee_409() throws Exception {
        Reservation r = reservation(6106);
        r.setStatut(StatutReservation.ANNULEE);
        reservationRepository.save(r);
        envoyer(r, PHOTO, null).andExpect(status().isConflict());
    }

    @Test
    void lAgenceNePeutPlusDecider() throws Exception {
        Reservation r = reservation(6108);
        when(lecteurPermis.lire(any(), anyString())).thenReturn(new PermisLu(false, "", "", "", "", "", List.of(), ""));
        String reponse = envoyer(r, PHOTO, null)
                .andExpect(jsonPath("$.statut").value("REFUSE"))
                .andExpect(jsonPath("$.motifs[1]").value(containsString("autre photo")))
                .andReturn().getResponse().getContentAsString();
        int id = com.jayway.jsonpath.JsonPath.read(reponse, "$.idVerification");
        mvc.perform(patch("/api/reservations/" + r.getIdReservation() + "/permis/" + id + "/decision")
                .contentType(MediaType.APPLICATION_JSON).content("{\"valide\":true}"))
                .andExpect(status().is4xxClientError());
        assertThatThrownBy(() -> verificationPermisService.exigerPermisClientValide(r.getIdReservation()))
                .isInstanceOf(ConflictException.class);
    }
}
