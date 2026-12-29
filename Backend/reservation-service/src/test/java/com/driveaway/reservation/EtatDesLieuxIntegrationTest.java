package com.driveaway.reservation;

import com.driveaway.reservation.client.VehiculeClient;
import com.driveaway.reservation.ia.AnalyseDommages;
import com.driveaway.reservation.ia.AnalyseDommages.DommageVu;
import com.driveaway.reservation.ia.AnalyseImpossibleException;
import com.driveaway.reservation.ia.AnalyseurDommages;
import com.driveaway.reservation.model.*;
import com.driveaway.reservation.repository.ContratRepository;
import com.driveaway.reservation.repository.ReservationRepository;
import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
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
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * État des lieux par photos : l'IA est simulée (aucun appel à Claude). Véhicules 6201 à 6299 réservés à ce test.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class EtatDesLieuxIntegrationTest {

    @Autowired
    MockMvc mvc;
    @Autowired
    ReservationRepository reservationRepository;
    @Autowired
    ContratRepository contratRepository;

    @MockBean
    AnalyseurDommages analyseur;
    @MockBean
    VehiculeClient vehiculeClient;
    @MockBean
    RabbitTemplate rabbitTemplate;

    static MockMultipartFile photo(String nom) {
        return new MockMultipartFile("photos", nom, "image/jpeg", nom.getBytes());
    }

    /** Contrat signé avec une caution de 1000, départ pas encore enregistré. */
    private Contrat contrat(long vehiculeId) {
        Reservation r = new Reservation();
        r.setClientId(1L);
        r.setVehiculeId(vehiculeId);
        r.setAgenceRetraitId(1L);
        r.setAgenceRetourId(1L);
        r.setDateDebut(LocalDate.now().plusDays(1));
        r.setDateFin(LocalDate.now().plusDays(4));
        r.setPrixJournalier(new BigDecimal("100.00"));
        r.setMontantEstime(new BigDecimal("400.00"));
        r.setStatut(StatutReservation.CONFIRMEE);
        reservationRepository.save(r);
        Contrat c = new Contrat();
        c.setReservation(r);
        c.setNumeroContrat("EDL-" + UUID.randomUUID().toString().substring(0, 8));
        c.setDateFinPrevue(r.getDateFin());
        c.setMontantTotal(new BigDecimal("400.00"));
        c.setCaution(new BigDecimal("1000.00"));
        c.setStatut(StatutContrat.EN_COURS);
        return contratRepository.save(c);
    }

    private void depart(Contrat c) {
        Contrat enBase = contratRepository.findById(c.getIdContrat()).orElseThrow();
        enBase.setKilometrageDepart(10000);
        enBase.setDateDebutEffective(LocalDate.now());
        contratRepository.save(enBase);
    }

    private ResultActions photos(Contrat c, String moment, MockMultipartFile... fichiers) throws Exception {
        var requete = multipart("/api/reservations/contrats/" + c.getIdContrat() + "/etat-des-lieux/photos");
        for (MockMultipartFile f : fichiers) {
            requete.file(f);
        }
        return mvc.perform(requete.param("moment", moment));
    }

    private String base(Contrat c) {
        return "/api/reservations/contrats/" + c.getIdContrat();
    }

    @Test
    void parcoursComplet_dommagesRetenusSurCaution_agentEcarteUnDommage_rapportDansLePdf() throws Exception {
        Contrat c = contrat(6201);

        photos(c, "RETOUR", photo("avant.jpg")).andExpect(status().isConflict());
        photos(c, "DEPART", photo("avant.jpg"), photo("arriere.jpg"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].nomFichier").value("avant.jpg"));
        depart(c);
        photos(c, "DEPART", photo("cote.jpg")).andExpect(status().isConflict());
        photos(c, "RETOUR", photo("avant.jpg"), photo("arriere.jpg")).andExpect(status().isCreated());

        when(analyseur.comparer(anyList(), anyList())).thenReturn(new AnalyseDommages(true, List.of(
                new DommageVu(TypeDommage.BOSSE, GraviteDommage.MOYENNE, "portière avant gauche", "bosse de 5 cm", 1),
                new DommageVu(TypeDommage.VITRE, GraviteDommage.GRAVE, "pare-brise", "fissure de 20 cm", 1)), ""));

        // 250 + 800 = 1050 : la caution (1000) est gardée en entier, 50 restent à payer
        mvc.perform(post(base(c) + "/etat-des-lieux/analyse"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("DOMMAGES_DETECTES"))
                .andExpect(jsonPath("$.dommages.length()").value(2))
                .andExpect(jsonPath("$.dommages[1].montant").value(800.00))
                .andExpect(jsonPath("$.montantDommages").value(1050.00))
                .andExpect(jsonPath("$.retenueCaution").value(1000.00))
                .andExpect(jsonPath("$.cautionRestituee").value(0.00))
                .andExpect(jsonPath("$.resteAPayer").value(50.00))
                .andExpect(jsonPath("$.nombrePhotosDepart").value(2));

        mvc.perform(get(base(c)))
                .andExpect(jsonPath("$.fraisDommages").value(1050.00))
                .andExpect(jsonPath("$.cautionRetenue").value(1000.00))
                .andExpect(jsonPath("$.cautionRestituee").value(0.00));

        // L'agent juge que la "fissure" est un reflet : seule la bosse est facturée
        mvc.perform(patch(base(c) + "/etat-des-lieux/dommages/2/ecarter"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dommages[1].ecarte").value(true))
                .andExpect(jsonPath("$.montantDommages").value(250.00))
                .andExpect(jsonPath("$.cautionRestituee").value(750.00))
                .andExpect(jsonPath("$.resteAPayer").value(0.00));
        mvc.perform(patch(base(c) + "/etat-des-lieux/dommages/9/ecarter")).andExpect(status().isNotFound());

        byte[] pdf = mvc.perform(get(base(c) + "/pdf")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
        PdfReader lecteur = new PdfReader(pdf);
        StringBuilder texte = new StringBuilder();
        for (int page = 1; page <= lecteur.getNumberOfPages(); page++) {
            texte.append(new PdfTextExtractor(lecteur).getTextFromPage(page));
        }
        assertThat(texte.toString()).contains("État des lieux par photos", "BOSSE", "portière avant gauche",
                "Caution restituée", "750.00 TND").doesNotContain("pare-brise");
    }

    @Test
    void iaLocale_dommagesRemplis_rienRetenuAvantLaValidation() throws Exception {
        Contrat c = contrat(6219);
        photos(c, "DEPART", photo("avant.jpg"));
        depart(c);
        photos(c, "RETOUR", photo("avant.jpg"));
        when(analyseur.aConfirmer()).thenReturn(true);
        when(analyseur.comparer(anyList(), anyList())).thenReturn(new AnalyseDommages(true, List.of(
                new DommageVu(TypeDommage.BOSSE, GraviteDommage.MOYENNE, "Portière", "", 1)), ""));
        mvc.perform(post(base(c) + "/etat-des-lieux/analyse"))
                .andExpect(jsonPath("$.statut").value("A_VERIFIER_MANUELLEMENT"))
                .andExpect(jsonPath("$.dommages[0].montant").value(250.00))
                .andExpect(jsonPath("$.retenueCaution").value(0.00));
        // L'agent corrige l'IA : le prix suit la gravité. Après la validation, plus rien ne change.
        String correction = "{\"type\":\"RAYURE\",\"gravite\":\"LEGERE\",\"emplacement\":\"Capot\"}";
        mvc.perform(patch(base(c) + "/etat-des-lieux/dommages/1").contentType(MediaType.APPLICATION_JSON).content(correction))
                .andExpect(jsonPath("$.dommages[0].type").value("RAYURE"))
                .andExpect(jsonPath("$.dommages[0].emplacement").value("Capot"))
                .andExpect(jsonPath("$.dommages[0].montant").value(80.00));
        mvc.perform(patch(base(c) + "/etat-des-lieux/validation"))
                .andExpect(jsonPath("$.statut").value("DOMMAGES_DETECTES"))
                .andExpect(jsonPath("$.retenueCaution").value(80.00));
        mvc.perform(patch(base(c) + "/etat-des-lieux/dommages/1").contentType(MediaType.APPLICATION_JSON).content(correction))
                .andExpect(status().isConflict());
    }

    @Test
    void photos_listeTelechargementEtSuppression() throws Exception {
        Contrat c = contrat(6202);
        photos(c, "DEPART", photo("avant.jpg"), photo("rate.jpg")).andExpect(status().isCreated());
        String url = com.jayway.jsonpath.JsonPath.read(
                mvc.perform(get(base(c) + "/etat-des-lieux/photos")).andReturn().getResponse().getContentAsString(),
                "$[1].url");
        mvc.perform(get(url))
                .andExpect(status().isOk())
                .andExpect(content().contentType("image/jpeg"))
                .andExpect(content().bytes("rate.jpg".getBytes()));
        mvc.perform(delete(url)).andExpect(status().isNoContent());
        mvc.perform(get(base(c) + "/etat-des-lieux/photos")).andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void iaIndisponible_aVerifierManuellement_sansRetenue() throws Exception {
        Contrat c = contrat(6203);
        photos(c, "DEPART", photo("avant.jpg")).andExpect(status().isCreated());
        depart(c);
        photos(c, "RETOUR", photo("avant.jpg")).andExpect(status().isCreated());
        when(analyseur.comparer(anyList(), anyList()))
                .thenThrow(new AnalyseImpossibleException("Service d'IA indisponible"));

        mvc.perform(post(base(c) + "/etat-des-lieux/analyse"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("A_VERIFIER_MANUELLEMENT"))
                .andExpect(jsonPath("$.remarque").value(containsString("Service d'IA indisponible")))
                .andExpect(jsonPath("$.retenueCaution").value(0.00))
                .andExpect(jsonPath("$.cautionRestituee").value(1000.00));
        mvc.perform(get(base(c))).andExpect(jsonPath("$.fraisDommages").doesNotExist());
    }

    @Test
    void photosImpossiblesAComparer_aVerifierManuellement() throws Exception {
        Contrat c = contrat(6204);
        photos(c, "DEPART", photo("avant.jpg")).andExpect(status().isCreated());
        depart(c);
        photos(c, "RETOUR", photo("arriere.jpg")).andExpect(status().isCreated());
        when(analyseur.comparer(anyList(), anyList())).thenReturn(new AnalyseDommages(false, List.of(
                new DommageVu(TypeDommage.RAYURE, GraviteDommage.LEGERE, "pare-chocs", "rayure", 1)),
                "les photos ne montrent pas les mêmes côtés"));

        mvc.perform(post(base(c) + "/etat-des-lieux/analyse"))
                .andExpect(jsonPath("$.statut").value("A_VERIFIER_MANUELLEMENT"))
                .andExpect(jsonPath("$.dommages.length()").value(1))
                .andExpect(jsonPath("$.retenueCaution").value(0.00))
                .andExpect(jsonPath("$.remarque").value(containsString("impossibles à comparer")));
    }

    @Test
    void sansDommage_cautionRendue_etRelancerRemplaceLeRapport() throws Exception {
        Contrat c = contrat(6205);
        photos(c, "DEPART", photo("avant.jpg")).andExpect(status().isCreated());
        depart(c);
        photos(c, "RETOUR", photo("avant.jpg")).andExpect(status().isCreated());
        when(analyseur.comparer(anyList(), anyList())).thenReturn(new AnalyseDommages(true, List.of(
                new DommageVu(TypeDommage.RAYURE, GraviteDommage.LEGERE, "aile", "rayure", 1)), ""));
        mvc.perform(post(base(c) + "/etat-des-lieux/analyse")).andExpect(jsonPath("$.montantDommages").value(80.00));

        when(analyseur.comparer(anyList(), anyList())).thenReturn(new AnalyseDommages(true, List.of(), ""));
        mvc.perform(post(base(c) + "/etat-des-lieux/analyse"))
                .andExpect(jsonPath("$.statut").value("AUCUN_DOMMAGE"))
                .andExpect(jsonPath("$.dommages.length()").value(0))
                .andExpect(jsonPath("$.cautionRestituee").value(1000.00));
        mvc.perform(get(base(c))).andExpect(jsonPath("$.fraisDommages").value(0.00));
    }

    @Test
    void erreurs_formatPhotosManquantesTropDePhotosEtRapportAbsent() throws Exception {
        Contrat c = contrat(6206);
        photos(c, "DEPART", new MockMultipartFile("photos", "doc.pdf", "application/pdf", new byte[]{1}))
                .andExpect(status().isBadRequest());
        photos(c, "DEPART", photo("1.jpg"), photo("2.jpg"), photo("3.jpg"), photo("4.jpg"), photo("5.jpg"),
                photo("6.jpg"), photo("7.jpg")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("Au maximum 6")));
        mvc.perform(get(base(c) + "/etat-des-lieux")).andExpect(status().isNotFound());
        mvc.perform(post(base(c) + "/etat-des-lieux/analyse")).andExpect(status().isConflict());   // pas parti
        depart(c);
        mvc.perform(post(base(c) + "/etat-des-lieux/analyse"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(containsString("au moins une photo")));
    }

    @Test
    void sansIa_lAgentSaisitLesDommages_puisValide() throws Exception {
        Contrat c = contrat(6207);
        String dommage = "{\"type\":\"BOSSE\",\"gravite\":\"MOYENNE\",\"emplacement\":\"aile droite\"}";
        mvc.perform(post(base(c) + "/etat-des-lieux/dommages").contentType(MediaType.APPLICATION_JSON).content(dommage))
                .andExpect(status().isConflict());   // véhicule pas encore parti
        depart(c);
        mvc.perform(post(base(c) + "/etat-des-lieux/dommages").contentType(MediaType.APPLICATION_JSON).content(dommage))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("A_VERIFIER_MANUELLEMENT"))
                .andExpect(jsonPath("$.dommages[0].montant").value(250.00))
                .andExpect(jsonPath("$.retenueCaution").value(0.00));   // rien n'est retenu avant la validation
        mvc.perform(patch(base(c) + "/etat-des-lieux/validation"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("DOMMAGES_DETECTES"))
                .andExpect(jsonPath("$.retenueCaution").value(250.00))
                .andExpect(jsonPath("$.cautionRestituee").value(750.00));
        mvc.perform(get(base(c))).andExpect(jsonPath("$.cautionRetenue").value(250.00));
        // Écarter le dommage après coup rend la caution entière
        mvc.perform(patch(base(c) + "/etat-des-lieux/dommages/1/ecarter"))
                .andExpect(jsonPath("$.statut").value("AUCUN_DOMMAGE"))
                .andExpect(jsonPath("$.cautionRestituee").value(1000.00));
    }
}
