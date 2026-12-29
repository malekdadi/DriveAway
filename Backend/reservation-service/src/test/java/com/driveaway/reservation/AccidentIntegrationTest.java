package com.driveaway.reservation;

import com.driveaway.reservation.client.VehiculeClient;
import com.driveaway.reservation.config.RabbitMQConfig;
import com.driveaway.reservation.ia.AnalyseImpossibleException;
import com.driveaway.reservation.ia.LecteurRecitAccident;
import com.driveaway.reservation.ia.RecitLu;
import com.driveaway.reservation.model.*;
import com.driveaway.reservation.repository.ContratRepository;
import com.driveaway.reservation.repository.ReservationRepository;
import com.jayway.jsonpath.JsonPath;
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
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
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

/** Déclaration d'accident : l'IA est simulée. Véhicules 7701 à 7799 réservés à ce test. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AccidentIntegrationTest {

    @Autowired
    MockMvc mvc;
    @Autowired
    ReservationRepository reservations;
    @Autowired
    ContratRepository contrats;
    @MockBean
    LecteurRecitAccident lecteur;
    @MockBean
    VehiculeClient vehiculeClient;
    @MockBean
    RabbitTemplate rabbitTemplate;

    final LocalDate hier = LocalDate.now().minusDays(1);

    /** Location commencée il y a 3 jours ; la voiture est chez le client si {@code partie}. */
    private Contrat location(long vehiculeId, boolean partie) {
        Reservation r = new Reservation();
        r.setClientId(1L);
        r.setVehiculeId(vehiculeId);
        r.setAgenceRetraitId(1L);
        r.setAgenceRetourId(1L);
        r.setDateDebut(LocalDate.now().minusDays(3));
        r.setDateFin(LocalDate.now().plusDays(3));
        r.setPrixJournalier(new BigDecimal("100.00"));
        r.setMontantEstime(new BigDecimal("700.00"));
        r.setStatut(StatutReservation.CONFIRMEE);
        reservations.save(r);
        Contrat c = new Contrat();
        c.setReservation(r);
        c.setNumeroContrat("ACC-T-" + UUID.randomUUID().toString().substring(0, 8));
        c.setDateFinPrevue(r.getDateFin());
        c.setMontantTotal(new BigDecimal("700.00"));
        c.setCaution(new BigDecimal("500.00"));
        c.setStatut(StatutContrat.EN_COURS);
        if (partie) {
            c.setDateDebutEffective(r.getDateDebut());
            c.setKilometrageDepart(10000);
        }
        return contrats.save(c);
    }

    private String url(Contrat c) {
        return "/api/reservations/" + c.getReservation().getIdReservation() + "/accidents";
    }

    private ResultActions analyser(Contrat c, String recit) throws Exception {
        return mvc.perform(post(url(c) + "/analyse").contentType(MediaType.APPLICATION_JSON)
                .content("{\"recit\":\"" + recit + "\"}"));
    }

    private ResultActions declarer(Contrat c, LocalDate date, boolean blesses, boolean roulable) throws Exception {
        return mvc.perform(post(url(c)).contentType(MediaType.APPLICATION_JSON).content("""
                {"recit":"Accident hier à Sousse","dateAccident":"%s","lieu":"Sousse","degats":["pare-choc cassé"],
                 "blesses":%s,"roulable":%s}""".formatted(date, blesses, roulable)));
    }

    private long id(ResultActions r) throws Exception {
        return ((Number) JsonPath.read(r.andReturn().getResponse().getContentAsString(), "$.idDossier")).longValue();
    }

    @Test
    void recitComplet_ficheRemplie_sansRienEnregistrer() throws Exception {
        Contrat c = location(7701, true);
        when(lecteur.lire(anyString())).thenReturn(new RecitLu("hier", "Sousse", List.of("pare-choc cassé")));
        analyser(c, "Accident hier à Sousse, pare-choc cassé, pas de blessé").andExpect(status().isOk())
                .andExpect(jsonPath("$.dateAccident").value(hier.toString()))
                .andExpect(jsonPath("$.lieu").value("Sousse"))
                .andExpect(jsonPath("$.degats[0]").value("pare-choc cassé"))
                .andExpect(jsonPath("$.blesses").value(false))
                .andExpect(jsonPath("$.alerte").value(nullValue()))
                .andExpect(jsonPath("$.questions.length()").value(1))
                .andExpect(jsonPath("$.questions[0]").value(containsString("roule-t-elle")));
        mvc.perform(get(url(c))).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void inventionsDeLIaEcartees_questionsPosees() throws Exception {
        Contrat c = location(7702, true);
        when(lecteur.lire(anyString())).thenReturn(new RecitLu("le jour", "la ville", List.of("partie abîmée")));
        analyser(c, "J'ai eu un accident").andExpect(status().isOk())
                .andExpect(jsonPath("$.dateAccident").value(nullValue()))
                .andExpect(jsonPath("$.lieu").value(nullValue()))
                .andExpect(jsonPath("$.degats.length()").value(0))
                .andExpect(jsonPath("$.blesses").value(nullValue()))
                .andExpect(jsonPath("$.questions.length()").value(5))
                .andExpect(jsonPath("$.questions", hasItem("Où a eu lieu l'accident ?")));
    }

    @Test
    void iaArretee_leClientRemplitLaFiche() throws Exception {
        Contrat c = location(7703, true);
        when(lecteur.lire(anyString())).thenThrow(new AnalyseImpossibleException("IA injoignable"));
        analyser(c, "Accident hier, aucun blessé").andExpect(status().isOk())
                .andExpect(jsonPath("$.iaDisponible").value(false))
                .andExpect(jsonPath("$.dateAccident").value(hier.toString()))
                .andExpect(jsonPath("$.blesses").value(false));
        declarer(c, hier, false, true).andExpect(status().isCreated());
    }

    @Test
    void dateHorsLocation_alertePuisRefus() throws Exception {
        Contrat c = location(7704, true);
        when(lecteur.lire(anyString())).thenReturn(new RecitLu("il y a 10 jours", "Sousse", List.of()));
        analyser(c, "Accident il y a 10 jours à Sousse")
                .andExpect(jsonPath("$.alerte").value(containsString("hors de la location")));
        declarer(c, LocalDate.now().minusDays(10), false, true).andExpect(status().isBadRequest());
        declarer(c, LocalDate.now().plusDays(1), false, true).andExpect(status().isBadRequest());
    }

    @Test
    void voiturePasChezLeClient_409_etSansContrat_404() throws Exception {
        declarer(location(7705, false), hier, false, true).andExpect(status().isConflict());
        mvc.perform(post("/api/reservations/999999/accidents/analyse").contentType(MediaType.APPLICATION_JSON)
                .content("{\"recit\":\"hier\"}")).andExpect(status().isNotFound());
    }

    @Test
    void parcoursComplet_agencePrevenue_controleAuRetour_puisCloture() throws Exception {
        Contrat c = location(7706, true);
        long id = id(declarer(c, hier, true, true).andExpect(status().isCreated())
                .andExpect(jsonPath("$.numero").value(containsString("ACC-")))
                .andExpect(jsonPath("$.statut").value("OUVERT")));
        verify(rabbitTemplate).convertAndSend(eq(RabbitMQConfig.EXCHANGE_EVENEMENTS),
                eq(RabbitMQConfig.ACCIDENT_DECLARE), argThat((Object m) -> m.toString().contains("URGENT")
                        && m.toString().contains("\"destinataire\":\"admin@driveaway.tn\"")), any(MessagePostProcessor.class));
        verify(vehiculeClient, never()).changerStatut(anyLong(), anyString());
        declarer(c, hier, true, true).andExpect(status().isConflict());   // même jour : déjà déclaré
        mvc.perform(get("/api/reservations/accidents")).andExpect(jsonPath("$[*].idDossier", hasItem((int) id)));

        String cloture = "/api/reservations/accidents/" + id + "/cloture";
        mvc.perform(patch(cloture)).andExpect(status().isConflict());     // voiture pas encore rendue
        mvc.perform(patch("/api/reservations/contrats/" + c.getIdContrat() + "/retour")
                .contentType(MediaType.APPLICATION_JSON).content("{\"kilometrageRetour\":10200}")).andExpect(status().isOk());
        verify(vehiculeClient).changerStatut(7706L, "EN_MAINTENANCE");
        verify(vehiculeClient, never()).changerStatut(7706L, "DISPONIBLE");
        verify(rabbitTemplate, never()).convertAndSend(eq("location.terminee"), any(Object.class));

        mvc.perform(patch(cloture)).andExpect(status().isOk()).andExpect(jsonPath("$.statut").value("CLOS"));
        verify(vehiculeClient).changerStatut(7706L, "DISPONIBLE");
        mvc.perform(patch(cloture)).andExpect(status().isConflict());
    }

    @Test
    void voitureImmobilisee_enMaintenanceTout_deSuite() throws Exception {
        declarer(location(7707, true), hier, false, false).andExpect(status().isCreated());
        verify(vehiculeClient).changerStatut(7707L, "EN_MAINTENANCE");
    }
}
