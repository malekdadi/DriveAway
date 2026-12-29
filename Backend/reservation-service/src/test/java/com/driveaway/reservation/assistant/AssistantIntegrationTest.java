package com.driveaway.reservation.assistant;

import com.driveaway.reservation.client.AgenceClient;
import com.driveaway.reservation.client.TarifClient;
import com.driveaway.reservation.client.VehiculeClient;
import com.driveaway.reservation.client.VehiculeDto;
import com.driveaway.reservation.client.VehiculeDto.Categorie;
import com.driveaway.reservation.ia.FauxClaude;
import com.driveaway.reservation.ia.FournisseurClientClaude;
import com.driveaway.reservation.model.Reservation;
import com.driveaway.reservation.model.StatutReservation;
import com.driveaway.reservation.repository.ReservationRepository;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Assistant de réservation de bout en bout : vrai SDK, vrais services, base H2, mais faux serveur Claude
 * (réponses scriptées). Véhicules 6301 à 6399 réservés à ce test.
 */
@SpringBootTest(properties = "driveaway.ia.active=true")
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AssistantIntegrationTest {

    static final long SUV = 6301;
    static final long SUV_PRIS = 6302;

    @Autowired
    MockMvc mvc;
    @Autowired
    ReservationRepository reservationRepository;

    @MockBean
    FournisseurClientClaude fournisseur;
    @MockBean
    VehiculeClient vehiculeClient;
    @MockBean
    AgenceClient agenceClient;
    @MockBean
    TarifClient tarifClient;
    @MockBean
    RabbitTemplate rabbitTemplate;

    FauxClaude claude;
    final LocalDate debut = LocalDate.now().plusDays(10);
    final LocalDate fin = LocalDate.now().plusDays(15);   // 6 jours

    @BeforeEach
    void preparer() throws Exception {
        claude = new FauxClaude();
        when(fournisseur.client()).thenReturn(claude.client);
        VehiculeDto suv = new VehiculeDto(SUV, "TU-1", "Kia", "Sportage", 1000, "DISPONIBLE", new Categorie(4L, "SUV"));
        VehiculeDto pris = new VehiculeDto(SUV_PRIS, "TU-2", "Hyundai", "Tucson", 900, "DISPONIBLE", new Categorie(4L, "SUV"));
        VehiculeDto citadine = new VehiculeDto(6303L, "TU-3", "Kia", "Picanto", 500, "DISPONIBLE", new Categorie(1L, "Citadine"));
        when(vehiculeClient.listerVehicules()).thenReturn(List.of(suv, pris, citadine));
        when(vehiculeClient.getVehicule(SUV)).thenReturn(suv);
        when(vehiculeClient.getVehicule(SUV_PRIS)).thenReturn(pris);
        when(agenceClient.getAgence(anyLong())).thenReturn(Map.of("idAgence", 1));
        when(agenceClient.listerAgences()).thenReturn(List.of(
                Map.of("idAgence", 1, "nom", "DriveAway Tunis Centre", "ville", "Tunis"),
                Map.of("idAgence", 2, "nom", "DriveAway Sousse", "ville", "Sousse")));
    }

    @AfterEach
    void fermer() {
        claude.close();
    }

    private ResultActions ecrire(String conversationId, String message) throws Exception {
        String corps = conversationId == null
                ? "{\"clientId\":1,\"message\":\"%s\"}".formatted(message)
                : "{\"conversationId\":\"%s\",\"clientId\":1,\"message\":\"%s\"}".formatted(conversationId, message);
        return mvc.perform(post("/api/reservations/assistant/messages")
                .contentType(MediaType.APPLICATION_JSON).content(corps));
    }

    @Test
    void demandeEnLangageNaturel_outils_proposition_puisConfirmationParLeClient() throws Exception {
        claude.outil("toolu_1", "rechercher_vehicules", Map.of("categorie", "SUV"))
                .outil("toolu_2", "lister_agences", Map.of("ville", "Tunis"))
                .outil("toolu_3", "proposer_reservation", Map.of("vehiculeId", SUV, "dateDebut", debut.toString(),
                        "dateFin", fin.toString(), "agenceRetraitId", 1, "agenceRetourId", 0))
                .texte("Je vous propose le Kia Sportage pour 900 DT. Cliquez sur « Confirmer ».");

        String reponse = ecrire(null, "Je veux un SUV du 10 au 15 à Tunis, pas plus de 1000 DT")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reponse").value(containsString("Kia Sportage")))
                .andExpect(jsonPath("$.outilsUtilises.length()").value(3))
                .andExpect(jsonPath("$.outilsUtilises[0]").value("Recherche des véhicules SUV : 2"))
                .andExpect(jsonPath("$.proposition.vehiculeId").value(SUV))
                .andExpect(jsonPath("$.proposition.dureeJours").value(6))
                .andExpect(jsonPath("$.proposition.prixJournalier").value(150))
                .andExpect(jsonPath("$.proposition.montantTotal").value(900.00))
                .andExpect(jsonPath("$.confirmation").value(containsString("/confirmation")))
                .andReturn().getResponse().getContentAsString();

        // Ce que Claude a reçu : outils déclarés, puis résultats des outils (prix venant du service)
        assertThat(claude.requetes).hasSize(4);
        assertThat(claude.requetes.get(0)).contains("\"name\":\"proposer_reservation\"", "\"name\":\"calendrier_prix\"",
                "Date du jour : " + LocalDate.now(), "\"effort\":\"medium\"", "\"fallbacks\":\"default\"",
                "\"strict\":true");
        assertThat(claude.requetes.get(1)).contains("toolu_1", "Sportage", "prixJournalier\\\":150")
                .doesNotContain("Picanto");
        assertThat(claude.requetes.get(2)).contains("DriveAway Tunis Centre").doesNotContain("Sousse");
        assertThat(claude.requetes.get(3)).contains("toolu_3", "n'est PAS encore créée");

        // Aucune réservation tant que le client n'a pas confirmé
        assertThat(reservationRepository.findAll()).noneMatch(r -> r.getVehiculeId() == SUV);

        String conversationId = JsonPath.read(reponse, "$.conversationId");
        mvc.perform(post("/api/reservations/assistant/conversations/" + conversationId + "/confirmation")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"clientId\":1}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.vehiculeId").value(SUV))
                .andExpect(jsonPath("$.montantEstime").value(900.00))
                .andExpect(jsonPath("$.statut").value("EN_ATTENTE"));

        // Une deuxième confirmation n'est pas possible ; le message suivant contient la confirmation
        mvc.perform(post("/api/reservations/assistant/conversations/" + conversationId + "/confirmation")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"clientId\":1}"))
                .andExpect(status().isConflict());
        claude.texte("Parfait, bonne route !");
        ecrire(conversationId, "Merci").andExpect(status().isOk()).andExpect(jsonPath("$.proposition").doesNotExist());
        assertThat(claude.requetes.get(4)).contains("J'ai confirmé la proposition", "toolu_3");
    }

    @Test
    void vehiculeDejaReserve_erreurRenvoyeeAClaude_quiPeutLExpliquer() throws Exception {
        Reservation r = new Reservation();
        r.setClientId(9L);
        r.setVehiculeId(SUV_PRIS);
        r.setAgenceRetraitId(1L);
        r.setAgenceRetourId(1L);
        r.setDateDebut(debut);
        r.setDateFin(fin);
        r.setPrixJournalier(new BigDecimal("150.00"));
        r.setMontantEstime(new BigDecimal("900.00"));
        r.setStatut(StatutReservation.CONFIRMEE);
        reservationRepository.save(r);

        claude.outil("toolu_1", "proposer_reservation", Map.of("vehiculeId", SUV_PRIS, "dateDebut", debut.toString(),
                        "dateFin", fin.toString(), "agenceRetraitId", 1, "agenceRetourId", 0))
                .texte("Ce Tucson est déjà loué à ces dates.");

        ecrire(null, "Le Tucson du 10 au 15")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.proposition").doesNotExist())
                .andExpect(jsonPath("$.outilsUtilises[0]").value(containsString("indisponible")));
        assertThat(claude.requetes.get(1)).contains("\"is_error\":true", "indisponible");
    }

    @Test
    void calendrierDesPrix_resultatCompactPourClaude() throws Exception {
        claude.outil("toolu_1", "calendrier_prix", Map.of("vehiculeId", SUV, "debutFenetre", debut.toString(),
                        "finFenetre", debut.plusDays(20).toString(), "dureeJours", 6, "agenceRetraitId", 1,
                        "agenceRetourId", 0))
                .texte("Le moins cher est le " + debut + ".");
        ecrire(null, "Quand est-ce le moins cher ?")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.outilsUtilises[0]").value(containsString("6 jours")));
        assertThat(claude.requetes.get(1)).contains("meilleureOffre", "offresLesMoinsCheres", "suggestionsDuree");
    }

    @Test
    void conversationDUnAutreClient_404_etConfirmationSansProposition_409() throws Exception {
        claude.texte("Bonjour ! Que puis-je faire pour vous ?");
        String reponse = ecrire(null, "Bonjour").andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String conversationId = JsonPath.read(reponse, "$.conversationId");

        mvc.perform(post("/api/reservations/assistant/messages").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"conversationId\":\"%s\",\"clientId\":2,\"message\":\"x\"}".formatted(conversationId)))
                .andExpect(status().isNotFound());
        mvc.perform(post("/api/reservations/assistant/conversations/" + conversationId + "/confirmation")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"clientId\":1}"))
                .andExpect(status().isConflict());
    }

    @Test
    void iaIndisponible_503_etLeMessagePeutEtreRenvoye() throws Exception {
        claude.texte("Bonjour !");
        String reponse = ecrire(null, "Bonjour").andReturn().getResponse().getContentAsString();
        String conversationId = JsonPath.read(reponse, "$.conversationId");

        claude.erreur(400);
        ecrire(conversationId, "Un SUV ?").andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.message").value(containsString("Assistant indisponible")));

        // L'historique n'a pas gardé le message en échec : renvoyé, il est accepté
        claude.texte("Oui, pour quelles dates ?");
        ecrire(conversationId, "Un SUV ?").andExpect(status().isOk());
        String dernier = claude.requetes.get(claude.requetes.size() - 1);
        assertThat(dernier.split("Un SUV \\?", -1)).hasSize(2);   // une seule fois dans l'historique
    }

    @Test
    void messageVide_400() throws Exception {
        ecrire(null, " ").andExpect(status().isBadRequest());
    }

    @Test
    void tarifsDuCatalogue_remplacentLePrixDeLaCategorie() throws Exception {
        claude.outil("toolu_1", "proposer_reservation", Map.of("vehiculeId", SUV, "dateDebut", debut.plusDays(30).toString(),
                        "dateFin", debut.plusDays(31).toString(), "agenceRetraitId", 1, "agenceRetourId", 0))
                .texte("Voici ma proposition.");
        mvc.perform(post("/api/reservations/assistant/messages").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"clientId\":1,\"message\":\"Un SUV\",\"tarifs\":{\"" + SUV + "\":285}}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.proposition.prixJournalier").value(285))
                .andExpect(jsonPath("$.proposition.montantTotal").value(570.00));
    }

    @Test
    void tarifOfficiel_prioritaireSurCeluiEnvoyeParLeNavigateur() throws Exception {
        when(tarifClient.listerTarifs()).thenReturn(List.of(
                new TarifClient.TarifVehicule("vehicule-" + SUV, new java.math.BigDecimal("690"))));
        claude.outil("toolu_1", "proposer_reservation", Map.of("vehiculeId", SUV, "dateDebut", debut.plusDays(30).toString(),
                        "dateFin", debut.plusDays(31).toString(), "agenceRetraitId", 1, "agenceRetourId", 0))
                .texte("Voici ma proposition.");
        mvc.perform(post("/api/reservations/assistant/messages").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"clientId\":1,\"message\":\"Un SUV\",\"tarifs\":{\"" + SUV + "\":1}}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.proposition.prixJournalier").value(690));
    }
}
