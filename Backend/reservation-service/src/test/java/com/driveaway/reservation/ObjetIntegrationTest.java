package com.driveaway.reservation;

import com.driveaway.reservation.client.UserClient;
import com.driveaway.reservation.client.VehiculeClient;
import com.driveaway.reservation.client.VehiculeDto;
import com.driveaway.reservation.config.RabbitMQConfig;
import com.driveaway.reservation.ia.AnalyseImpossibleException;
import com.driveaway.reservation.ia.LecteurObjet;
import com.driveaway.reservation.model.*;
import com.driveaway.reservation.repository.ContratRepository;
import com.driveaway.reservation.repository.ObjetPerduRepository;
import com.driveaway.reservation.repository.ObjetTrouveRepository;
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
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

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

/** Objets oubliés, IA simulée. Clio (7901) rendue par Sarra (client 2), Golf (7902) non louée. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ObjetIntegrationTest {

    static final long CLIO = 7901;
    static final long GOLF = 7902;
    static final String URL = "/api/reservations";

    @Autowired
    MockMvc mvc;
    @Autowired
    ReservationRepository reservations;
    @Autowired
    ContratRepository contrats;
    @Autowired
    ObjetPerduRepository perdus;
    @Autowired
    ObjetTrouveRepository trouves;
    @MockBean
    LecteurObjet lecteur;
    @MockBean
    VehiculeClient vehiculeClient;
    @MockBean
    UserClient userClient;
    @MockBean
    RabbitTemplate rabbitTemplate;

    final List<Contrat> crees = new ArrayList<>();
    long sarra;

    @BeforeEach
    void preparer() {
        when(vehiculeClient.listerVehicules()).thenReturn(List.of(
                new VehiculeDto(CLIO, "TU-1", "Renault", "Clio", 1, "DISPONIBLE", null),
                new VehiculeDto(GOLF, "TU-2", "Volkswagen", "Golf", 1, "DISPONIBLE", null)));
        when(userClient.getUser(anyLong())).thenReturn(Map.of("email", "sarra@test.tn"));
        sarra = location(2, 1000);
    }

    @AfterEach
    void nettoyer() {
        perdus.deleteAll();
        trouves.deleteAll();
        crees.forEach(c -> {
            contrats.deleteById(c.getIdContrat());
            reservations.deleteById(c.getReservation().getIdReservation());
        });
    }

    private long location(long client, Integer kilometrageDepart) {
        Reservation r = new Reservation();
        r.setClientId(client);
        r.setVehiculeId(CLIO);
        r.setAgenceRetraitId(1L);
        r.setAgenceRetourId(1L);
        r.setDateDebut(LocalDate.now().minusDays(5));
        r.setDateFin(LocalDate.now().minusDays(2));
        r.setPrixJournalier(new BigDecimal("100.00"));
        r.setMontantEstime(new BigDecimal("400.00"));
        r.setStatut(StatutReservation.TERMINEE);
        reservations.save(r);
        Contrat c = new Contrat();
        c.setReservation(r);
        c.setNumeroContrat("OB-T-" + UUID.randomUUID().toString().substring(0, 8));
        c.setDateFinPrevue(r.getDateFin());
        c.setMontantTotal(new BigDecimal("400.00"));
        c.setCaution(new BigDecimal("500.00"));
        c.setKilometrageDepart(kilometrageDepart);
        c.setDateDebutEffective(kilometrageDepart == null ? null : r.getDateDebut());
        c.setStatut(StatutContrat.TERMINE);
        crees.add(contrats.save(c));
        return r.getIdReservation();
    }

    private ResultActions declarer(long reservation, String description) throws Exception {
        return mvc.perform(post(URL + "/" + reservation + "/objets-perdus").contentType(MediaType.APPLICATION_JSON)
                .content("{\"description\":\"%s\",\"categorie\":\"LUNETTES\",\"couleur\":\"NOIR\"}".formatted(description)));
    }

    private ResultActions noter(long voiture) throws Exception {
        return mvc.perform(post(URL + "/objets-trouves").contentType(MediaType.APPLICATION_JSON).content("""
                {"vehiculeId":%d,"dateTrouve":"%s","description":"Ray-Ban sous le siège","categorie":"LUNETTES","couleur":"NOIR"}"""
                .formatted(voiture, LocalDate.now().minusDays(1))));
    }

    private static int id(ResultActions r, String champ) throws Exception {
        return JsonPath.read(r.andReturn().getResponse().getContentAsString(), "$." + champ);
    }

    private void verifierPrevenu(int fois) {
        verify(rabbitTemplate, times(fois)).convertAndSend(eq(RabbitMQConfig.EXCHANGE_EVENEMENTS),
                eq(RabbitMQConfig.OBJET_RETROUVE), argThat((Object m) -> m.toString().contains("sarra@test.tn")
                        && !m.toString().contains("Ray-Ban")), any(MessagePostProcessor.class));
    }

    @Test
    void memeVoiture_correspondance_clientPrevenu_puisRendu() throws Exception {
        int perdu = id(declarer(sarra, "Lunettes noires").andExpect(status().isCreated())
                .andExpect(jsonPath("$.statut").value("RECHERCHE")), "idObjetPerdu");
        verifierPrevenu(0);
        int trouve = id(noter(CLIO).andExpect(status().isCreated())
                .andExpect(jsonPath("$.correspondances[0].clientId").value(2)), "idObjetTrouve");
        verifierPrevenu(1);
        mvc.perform(get(URL + "/" + sarra + "/objets-perdus")).andExpect(jsonPath("$[0].statut").value("PROPOSE"));

        String remise = URL + "/objets-trouves/" + trouve + "/remise?objetPerduId=" + perdu;
        mvc.perform(patch(remise)).andExpect(status().isOk()).andExpect(jsonPath("$.dateRemise").isNotEmpty());
        mvc.perform(patch(remise)).andExpect(status().isConflict());
        mvc.perform(get(URL + "/" + sarra + "/objets-perdus")).andExpect(jsonPath("$[0].statut").value("RENDU"));
        mvc.perform(get(URL + "/objets-perdus")).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(delete(URL + "/objets-trouves/" + trouve)).andExpect(status().isConflict());
    }

    @Test
    void autreVoiture_aucuneCorrespondance() throws Exception {
        declarer(sarra, "Lunettes noires");
        noter(GOLF).andExpect(status().isCreated()).andExpect(jsonPath("$.correspondances.length()").value(0));
        verifierPrevenu(0);
        mvc.perform(get(URL + "/" + sarra + "/objets-perdus")).andExpect(jsonPath("$[0].statut").value("RECHERCHE"));
    }

    @Test
    void objetTrouveAvantLaDeclaration_puisPasLeBon() throws Exception {
        int trouve = id(noter(CLIO), "idObjetTrouve");
        int perdu = id(declarer(sarra, "Lunettes noires").andExpect(jsonPath("$.statut").value("PROPOSE")), "idObjetPerdu");
        verifierPrevenu(1);
        mvc.perform(patch(URL + "/objets-trouves/" + trouve + "/refus?objetPerduId=" + perdu))
                .andExpect(status().isOk()).andExpect(jsonPath("$.correspondances.length()").value(0));
        mvc.perform(get(URL + "/" + sarra + "/objets-perdus")).andExpect(jsonPath("$[0].statut").value("RECHERCHE"));
        mvc.perform(patch(URL + "/objets-trouves/" + trouve + "/remise?objetPerduId=" + perdu))
                .andExpect(status().isConflict());
        mvc.perform(delete(URL + "/objets-trouves/" + trouve)).andExpect(status().isNoContent());
    }

    @Test
    void refus_doublon_voitureJamaisPrise_voitureInconnue() throws Exception {
        declarer(sarra, "Lunettes noires");
        declarer(sarra, "lunettes NOIRES ").andExpect(status().isConflict());
        declarer(location(3, null), "Lunettes").andExpect(status().isConflict());
        noter(999999).andExpect(status().isNotFound());
        when(vehiculeClient.listerVehicules()).thenReturn(null);
        noter(CLIO).andExpect(status().isServiceUnavailable());
    }

    @Test
    void analyse_motSimpleSansIa_marqueParLIa_iaArretee() throws Exception {
        analyser("Lunettes noires").andExpect(jsonPath("$.categorie").value("LUNETTES"))
                .andExpect(jsonPath("$.couleur").value("NOIR"));
        verifyNoInteractions(lecteur);
        when(lecteur.categorie(anyString())).thenReturn(CategorieObjet.LUNETTES);
        analyser("mes ray-ban").andExpect(jsonPath("$.categorie").value("LUNETTES"))
                .andExpect(jsonPath("$.couleur").value(nullValue()));
        when(lecteur.categorie(anyString())).thenThrow(new AnalyseImpossibleException("arrêtée"));
        analyser("mes ray-ban").andExpect(status().isOk()).andExpect(jsonPath("$.categorie").value(nullValue()));
    }

    private ResultActions analyser(String description) throws Exception {
        return mvc.perform(post(URL + "/objets/analyse").contentType(MediaType.APPLICATION_JSON)
                .content("{\"description\":\"" + description + "\"}"));
    }
}
