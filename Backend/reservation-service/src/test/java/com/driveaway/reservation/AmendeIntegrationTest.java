package com.driveaway.reservation;

import com.driveaway.reservation.client.UserClient;
import com.driveaway.reservation.client.VehiculeClient;
import com.driveaway.reservation.client.VehiculeDto;
import com.driveaway.reservation.config.RabbitMQConfig;
import com.driveaway.reservation.ia.AmendeLue;
import com.driveaway.reservation.ia.AnalyseImpossibleException;
import com.driveaway.reservation.ia.LecteurAmende;
import com.driveaway.reservation.ia.LecteurAmendeTest;
import com.driveaway.reservation.model.*;
import com.driveaway.reservation.repository.AmendeRepository;
import com.driveaway.reservation.repository.ContratRepository;
import com.driveaway.reservation.repository.ReservationRepository;
import com.jayway.jsonpath.JsonPath;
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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Amendes : l'IA est simulée. Une voiture (7801) louée par Ali (client 1), Sarra (2) puis Karim (3). */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AmendeIntegrationTest {

    static final long CLIO = 7801;
    static final String URL = "/api/reservations/amendes";

    @Autowired
    MockMvc mvc;
    @Autowired
    ReservationRepository reservations;
    @Autowired
    ContratRepository contrats;
    @Autowired
    AmendeRepository amendes;
    @MockBean
    LecteurAmende lecteur;
    @MockBean
    VehiculeClient vehiculeClient;
    @MockBean
    UserClient userClient;
    @MockBean
    RabbitTemplate rabbitTemplate;

    final List<Contrat> crees = new ArrayList<>();
    Contrat sarra;

    @BeforeEach
    void preparer() {
        when(vehiculeClient.listerVehicules()).thenReturn(List.of(
                new VehiculeDto(CLIO, "TU-1234-AB", "Renault", "Clio", 1, "DISPONIBLE", null)));
        when(userClient.getUser(anyLong())).thenReturn(Map.of("email", "sarra@test.tn"));
        location(1, 25, 21);
        sarra = location(2, 19, 15);
        location(3, 15, null);       // départ le jour où Sarra rend la voiture, pas encore rendue
    }

    @AfterEach
    void nettoyer() {
        amendes.deleteAll();
        crees.forEach(c -> {
            contrats.deleteById(c.getIdContrat());
            reservations.deleteById(c.getReservation().getIdReservation());
        });
    }

    private Contrat location(long client, int departIlYA, Integer retourIlYA) {
        Reservation r = new Reservation();
        r.setClientId(client);
        r.setVehiculeId(CLIO);
        r.setAgenceRetraitId(1L);
        r.setAgenceRetourId(1L);
        r.setDateDebut(jour(departIlYA));
        r.setDateFin(jour(departIlYA).plusDays(2));   // date prévue : ne doit pas servir au calcul
        r.setPrixJournalier(new BigDecimal("100.00"));
        r.setMontantEstime(new BigDecimal("300.00"));
        r.setStatut(retourIlYA == null ? StatutReservation.CONFIRMEE : StatutReservation.TERMINEE);
        reservations.save(r);
        Contrat c = new Contrat();
        c.setReservation(r);
        c.setNumeroContrat("PV-T-" + UUID.randomUUID().toString().substring(0, 8));
        c.setDateFinPrevue(r.getDateFin());
        c.setMontantTotal(new BigDecimal("300.00"));
        c.setCaution(new BigDecimal("500.00"));
        c.setKilometrageDepart(1000);
        c.setDateDebutEffective(jour(departIlYA));
        c.setDateRetourEffective(retourIlYA == null ? null : jour(retourIlYA));
        c.setStatut(retourIlYA == null ? StatutContrat.EN_COURS : StatutContrat.TERMINE);
        crees.add(contrats.save(c));
        return c;
    }

    private static LocalDate jour(int ilYA) {
        return LocalDate.now().minusDays(ilYA);
    }

    private ResultActions enregistrer(String numero, String plaque, LocalDate date, Long contratId) throws Exception {
        return mvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content("""
                {"numeroPv":"%s","immatriculation":"%s","dateInfraction":"%s","montant":60,"motif":"Vitesse","contratId":%s}"""
                .formatted(numero, plaque, date, contratId)));
    }

    @Test
    void pvPendantUneLocation_clientTrouve_prevenu_puisPaye() throws Exception {
        ResultActions r = enregistrer("PV-1", "tu 1234 ab", jour(16), null).andExpect(status().isCreated())
                .andExpect(jsonPath("$.clientId").value(2)).andExpect(jsonPath("$.statut").value("A_PAYER"))
                .andExpect(jsonPath("$.fraisDossier").value(20.00)).andExpect(jsonPath("$.total").value(80.00));
        int id = JsonPath.read(r.andReturn().getResponse().getContentAsString(), "$.idAmende");
        verify(rabbitTemplate).convertAndSend(eq(RabbitMQConfig.EXCHANGE_EVENEMENTS), eq(RabbitMQConfig.AMENDE_RECUE),
                argThat((Object m) -> m.toString().contains("sarra@test.tn") && m.toString().contains("= 80 DT")),
                any(MessagePostProcessor.class));
        mvc.perform(get("/api/reservations/{id}/amendes", sarra.getReservation().getIdReservation()))
                .andExpect(jsonPath("$.length()").value(1));
        mvc.perform(patch(URL + "/" + id + "/paiement")).andExpect(jsonPath("$.statut").value("PAYEE"));
        mvc.perform(patch(URL + "/" + id + "/paiement")).andExpect(status().isConflict());
        mvc.perform(delete(URL + "/" + id)).andExpect(status().isConflict());
    }

    @Test
    void jourSansLocation_chargeAgence_sansFraisNiMessage() throws Exception {
        enregistrer("PV-2", "TU-1234-AB", jour(20), null).andExpect(status().isCreated())
                .andExpect(jsonPath("$.statut").value("CHARGE_AGENCE")).andExpect(jsonPath("$.clientId").value(nullValue()))
                .andExpect(jsonPath("$.total").value(60.00));
        verifyNoInteractions(rabbitTemplate);
    }

    @Test
    void plaqueInconnue_404_serviceArrete_503_dateFuture_400() throws Exception {
        enregistrer("PV-3", "TU-9999-ZZ", jour(16), null).andExpect(status().isNotFound());
        enregistrer("PV-3", "TU-1234-AB", LocalDate.now().plusDays(1), null).andExpect(status().isBadRequest());
        when(vehiculeClient.listerVehicules()).thenReturn(null);
        enregistrer("PV-3", "TU-1234-AB", jour(16), null).andExpect(status().isServiceUnavailable());
    }

    @Test
    void memePvDeuxFois_409_saufApresSuppression() throws Exception {
        int id = JsonPath.read(enregistrer("PV-2026-4", "TU-1234-AB", jour(16), null)
                .andReturn().getResponse().getContentAsString(), "$.idAmende");
        enregistrer("pv 2026 4", "TU-1234-AB", jour(16), null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(containsString("déjà traité")));
        mvc.perform(delete(URL + "/" + id)).andExpect(status().isNoContent());
        enregistrer("PV-2026-4", "TU-1234-AB", jour(16), null).andExpect(status().isCreated());
    }

    @Test
    void deuxClientsLeMemeJour_lAgentChoisit() throws Exception {
        mvc.perform(get(URL + "/responsable").param("immatriculation", "TU-1234-AB").param("date", jour(15).toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.voiture").value("Renault Clio"))
                .andExpect(jsonPath("$.locations.length()").value(2))
                .andExpect(jsonPath("$.locations[1].retour").value(nullValue()));
        enregistrer("PV-5", "TU-1234-AB", jour(15), null).andExpect(status().isConflict());
        enregistrer("PV-5", "TU-1234-AB", jour(15), crees.get(0).getIdContrat()).andExpect(status().isBadRequest());
        enregistrer("PV-5", "TU-1234-AB", jour(15), sarra.getIdContrat()).andExpect(status().isCreated())
                .andExpect(jsonPath("$.clientId").value(2));
    }

    @Test
    void lecture_ficheRemplie_photoFloueRefuseeAvantLIa() throws Exception {
        when(lecteur.lire(any())).thenReturn(new AmendeLue(true, "PV-6", "TU-1234-AB", "2026-01-12", "60,000 DT", ""));
        lire(LecteurAmendeTest.document(false)).andExpect(status().isOk())
                .andExpect(jsonPath("$.dateInfraction").value("2026-01-12"))
                .andExpect(jsonPath("$.montant").value(60.00)).andExpect(jsonPath("$.message").value(nullValue()));
        clearInvocations(lecteur);
        lire(LecteurAmendeTest.document(true)).andExpect(jsonPath("$.numeroPv").value(nullValue()))
                .andExpect(jsonPath("$.message").value(containsString("floue")));
        verifyNoInteractions(lecteur);
    }

    @Test
    void lecture_pasUnPv_ouIaArretee() throws Exception {
        when(lecteur.lire(any())).thenReturn(new AmendeLue(false, "", "", "", "20,500 DT", ""));
        lire(LecteurAmendeTest.document(false)).andExpect(jsonPath("$.montant").value(nullValue()))
                .andExpect(jsonPath("$.message").value(containsString("pas un PV")));
        when(lecteur.lire(any())).thenThrow(new AnalyseImpossibleException("arrêtée"));
        lire(LecteurAmendeTest.document(false)).andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value(containsString("à la main")));
        mvc.perform(multipart(URL + "/lecture").file(new MockMultipartFile("image", "a.pdf", "application/pdf",
                new byte[]{1}))).andExpect(status().isBadRequest());
    }

    private ResultActions lire(byte[] image) throws Exception {
        return mvc.perform(multipart(URL + "/lecture").file(new MockMultipartFile("image", "pv.png", "image/png", image)));
    }
}
