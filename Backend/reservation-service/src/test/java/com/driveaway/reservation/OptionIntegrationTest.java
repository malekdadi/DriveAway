package com.driveaway.reservation;

import com.driveaway.reservation.client.VehiculeClient;
import com.driveaway.reservation.client.VehiculeDto;
import com.driveaway.reservation.client.VehiculeDto.Categorie;
import com.driveaway.reservation.model.Reservation;
import com.driveaway.reservation.model.StatutReservation;
import com.driveaway.reservation.repository.ReservationRepository;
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
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItems;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class OptionIntegrationTest {

    // Agence et véhicules propres à ce test
    private static final long AGENCE = 901L;
    private static final long CLIO = 9101L;
    private static final long X5 = 9102L;

    @Autowired
    MockMvc mvc;
    @Autowired
    ReservationRepository reservationRepository;
    @MockBean
    VehiculeClient vehiculeClient;
    @MockBean
    RabbitTemplate rabbitTemplate;

    @BeforeEach
    void flotte() throws Exception {
        when(vehiculeClient.getVehicule(CLIO)).thenReturn(v(CLIO, "Citadine"));
        when(vehiculeClient.getVehicule(X5)).thenReturn(v(X5, "SUV"));
        stock("SIEGE_BEBE", 2);
        stock("GPS", 1);
    }

    private static VehiculeDto v(long id, String categorie) {
        return new VehiculeDto(id, "TU-" + id, "Marque", "Modele", 1000, "DISPONIBLE", new Categorie(1L, categorie));
    }

    private void stock(String code, int quantite) throws Exception {
        mvc.perform(put("/api/reservations/options/stock/" + AGENCE + "/" + code)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"quantite\":" + quantite + "}"))
                .andExpect(status().isOk());
    }

    /** Réservation de 100/jour, montant 100 × jours (pas de remise sous 7 jours). */
    private Reservation reservation(long vehiculeId, int debutDansJours, int finDansJours) {
        Reservation r = new Reservation();
        r.setClientId(1L);
        r.setVehiculeId(vehiculeId);
        r.setAgenceRetraitId(AGENCE);
        r.setAgenceRetourId(AGENCE);
        r.setDateDebut(LocalDate.now().plusDays(debutDansJours));
        r.setDateFin(LocalDate.now().plusDays(finDansJours));
        r.setPrixJournalier(new BigDecimal("100.00"));
        r.setMontantEstime(BigDecimal.valueOf(100L * (finDansJours - debutDansJours + 1)).setScale(2));
        r.setStatut(StatutReservation.EN_ATTENTE);
        return reservationRepository.save(r);
    }

    private ResultActions options(Reservation r, String json) throws Exception {
        return mvc.perform(put("/api/reservations/" + r.getIdReservation() + "/options")
                .contentType(MediaType.APPLICATION_JSON).content("{\"options\":" + json + "}"));
    }

    @Test
    void catalogue_contientLesQuatreOptionsDeBase() throws Exception {
        mvc.perform(get("/api/reservations/options/catalogue"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].code").value(hasItems("GPS", "SIEGE_BEBE", "CONDUCTEUR_SUPPLEMENTAIRE",
                        "ASSURANCE_TOUS_RISQUES")));
    }

    @Test
    void prix_desOptions_ajouteAuMontantEstime_puisRetireSiListeVide() throws Exception {
        Reservation r = reservation(CLIO, 10, 14);   // 5 jours, 500

        // GPS 5 × 5 = 25 ; 2 sièges bébé 4 × 5 × 2 = 40 → 65
        options(r, "[{\"code\":\"GPS\"},{\"code\":\"siege_bebe\",\"quantite\":2}]")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nombreJours").value(5))
                .andExpect(jsonPath("$.montantOptions").value(65.00))
                .andExpect(jsonPath("$.montantEstime").value(565.00));

        mvc.perform(get("/api/reservations/" + r.getIdReservation()))
                .andExpect(jsonPath("$.montantOptions").value(65.00))
                .andExpect(jsonPath("$.montantEstime").value(565.00));

        // Remplacement : plus aucune option → retour au prix de la location seule
        options(r, "[]").andExpect(status().isOk()).andExpect(jsonPath("$.montantEstime").value(500.00));
    }

    @Test
    void prix_plafonnePourUneLongueLocation() throws Exception {
        Reservation r = reservation(CLIO, 10, 29);   // 20 jours
        options(r, "[{\"code\":\"GPS\"}]")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lignes[0].plafonne").value(true))
                .andExpect(jsonPath("$.lignes[0].montant").value(50.00));   // 100 plafonné à 50
    }

    @Test
    void stock_compteJourParJour_dansLAgenceDeRetrait() throws Exception {
        Reservation a = reservation(CLIO, 10, 12);
        options(a, "[{\"code\":\"SIEGE_BEBE\",\"quantite\":2}]").andExpect(status().isOk());

        // Chevauche A le jour 11 et 12 : les 2 sièges sont pris
        Reservation b = reservation(9103L, 11, 13);
        options(b, "[{\"code\":\"SIEGE_BEBE\"}]")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(containsString("Plus assez de « Siège bébé »")));

        // Commence le lendemain de la fin de A : les 2 sièges sont revenus
        Reservation c = reservation(9104L, 13, 15);
        options(c, "[{\"code\":\"SIEGE_BEBE\",\"quantite\":2}]").andExpect(status().isOk());

        mvc.perform(get("/api/reservations/options/disponibilite").param("agenceId", String.valueOf(AGENCE))
                        .param("dateDebut", LocalDate.now().plusDays(10).toString())
                        .param("dateFin", LocalDate.now().plusDays(15).toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.code=='SIEGE_BEBE')].utilisationMax").value(2))
                .andExpect(jsonPath("$[?(@.code=='SIEGE_BEBE')].restant").value(0))
                .andExpect(jsonPath("$[?(@.code=='CONDUCTEUR_SUPPLEMENTAIRE')].stockLimite").value(false));
    }

    @Test
    void stock_libereParLAnnulation() throws Exception {
        Reservation a = reservation(CLIO, 10, 12);
        options(a, "[{\"code\":\"GPS\"}]").andExpect(status().isOk());
        Reservation b = reservation(9103L, 10, 12);
        options(b, "[{\"code\":\"GPS\"}]").andExpect(status().isConflict());

        mvc.perform(patch("/api/reservations/" + a.getIdReservation() + "/annulation")).andExpect(status().isOk());

        options(b, "[{\"code\":\"GPS\"}]").andExpect(status().isOk());
    }

    @Test
    void stock_sansStockDansLAgence_indisponible() throws Exception {
        Reservation r = reservation(CLIO, 10, 12);
        r.setAgenceRetraitId(999L);
        reservationRepository.save(r);
        options(r, "[{\"code\":\"GPS\"}]")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(containsString("stock 0")));
    }

    @Test
    void quantite_auDelaDuMaximum_400() throws Exception {
        Reservation r = reservation(CLIO, 10, 12);
        options(r, "[{\"code\":\"SIEGE_BEBE\",\"quantite\":4}]")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("Au plus 3")));
        options(r, "[{\"code\":\"GPS\"},{\"code\":\"GPS\"}]").andExpect(status().isBadRequest());
        options(r, "[{\"code\":\"JETSKI\"}]").andExpect(status().isNotFound());
    }

    @Test
    void conducteurSupplementaire_moinsDe21Ans_refuse_sinonAccepte() throws Exception {
        Reservation r = reservation(CLIO, 10, 12);
        String jeune = LocalDate.now().plusDays(10).minusYears(21).plusDays(1).toString();   // 21 ans le lendemain
        options(r, "[{\"code\":\"CONDUCTEUR_SUPPLEMENTAIRE\",\"conducteurs\":[{\"nomComplet\":\"Sami\",\"dateNaissance\":\""
                + jeune + "\"}]}]")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("au moins 21 ans")));

        // Sans conducteur : 400
        options(r, "[{\"code\":\"CONDUCTEUR_SUPPLEMENTAIRE\"}]").andExpect(status().isBadRequest());

        // Deux conducteurs majeurs : quantité 2, 8 × 3 jours × 2 = 48
        options(r, "[{\"code\":\"CONDUCTEUR_SUPPLEMENTAIRE\",\"conducteurs\":["
                + "{\"nomComplet\":\"Ali Ben Salah\",\"dateNaissance\":\"1995-01-01\",\"numeroPermis\":\"TN-1\"},"
                + "{\"nomComplet\":\"Ines Trabelsi\",\"dateNaissance\":\"1990-06-15\"}]}]")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lignes[0].quantite").value(2))
                .andExpect(jsonPath("$.lignes[0].conducteurs[0].nomComplet").value("Ali Ben Salah"))
                .andExpect(jsonPath("$.montantOptions").value(48.00));
    }

    @Test
    void suv_assuranceTousRisquesObligatoire_auChoixEtALaConfirmation() throws Exception {
        Reservation r = reservation(X5, 10, 12);

        options(r, "[{\"code\":\"GPS\"}]")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(containsString("obligatoire pour un véhicule de catégorie SUV")));
        mvc.perform(patch("/api/reservations/" + r.getIdReservation() + "/confirmation"))
                .andExpect(status().isConflict());

        options(r, "[{\"code\":\"GPS\"},{\"code\":\"ASSURANCE_TOUS_RISQUES\"}]").andExpect(status().isOk());
        mvc.perform(patch("/api/reservations/" + r.getIdReservation() + "/confirmation"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("CONFIRMEE"));
    }

    @Test
    void assurance_dependDeLaCategorieReservee_pasDuVehiculeDeRemplacement() throws Exception {
        long autreSuv = 9105L;
        when(vehiculeClient.getVehicule(autreSuv)).thenReturn(v(autreSuv, "SUV"));

        // SUV réservé, remplacé par un autre SUV (panne) : l'assurance reste obligatoire
        Reservation suvRemplace = reservation(autreSuv, 10, 12);
        suvRemplace.setVehiculeIdInitial(X5);
        reservationRepository.save(suvRemplace);
        options(suvRemplace, "[{\"code\":\"GPS\"}]")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(containsString("obligatoire")));

        // Citadine réservée, surclassée en SUV par l'agence : pas d'assurance imposée
        Reservation surclassee = reservation(X5, 20, 22);
        surclassee.setVehiculeIdInitial(CLIO);
        reservationRepository.save(surclassee);
        options(surclassee, "[{\"code\":\"GPS\"}]").andExpect(status().isOk());
    }

    @Test
    void citadine_seConfirmeSansAssurance() throws Exception {
        Reservation r = reservation(CLIO, 10, 12);
        mvc.perform(patch("/api/reservations/" + r.getIdReservation() + "/confirmation"))
                .andExpect(status().isOk());
    }

    @Test
    void prolongation_recompteLesOptions() throws Exception {
        Reservation r = reservation(CLIO, 10, 12);   // 3 jours, 300
        options(r, "[{\"code\":\"SIEGE_BEBE\"}]").andExpect(jsonPath("$.montantEstime").value(312.00));

        // +2 jours : location 500 + siège 4 × 5 = 20 → 520
        mvc.perform(patch("/api/reservations/" + r.getIdReservation() + "/prolongation")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nouvelleDateFin\":\"" + LocalDate.now().plusDays(14) + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.montantOptions").value(20.00))
                .andExpect(jsonPath("$.montantEstime").value(520.00));
    }

    @Test
    void prolongation_refuseeSiLeStockNeSuitPas() throws Exception {
        Reservation r = reservation(CLIO, 10, 12);
        options(r, "[{\"code\":\"GPS\"}]").andExpect(status().isOk());
        Reservation suivante = reservation(9103L, 13, 15);
        options(suivante, "[{\"code\":\"GPS\"}]").andExpect(status().isOk());

        mvc.perform(patch("/api/reservations/" + r.getIdReservation() + "/prolongation")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nouvelleDateFin\":\"" + LocalDate.now().plusDays(13) + "\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(containsString("GPS")));
    }

    @Test
    void reservationAnnulee_optionsFigees_etSuppressionPossible() throws Exception {
        Reservation r = reservation(CLIO, 10, 12);
        options(r, "[{\"code\":\"GPS\"}]").andExpect(status().isOk());

        mvc.perform(delete("/api/reservations/" + r.getIdReservation())).andExpect(status().isNoContent());
        assertThat(reservationRepository.findById(r.getIdReservation())).isEmpty();

        Reservation annulee = reservation(CLIO, 20, 22);
        annulee.setStatut(StatutReservation.ANNULEE);
        reservationRepository.save(annulee);
        options(annulee, "[{\"code\":\"GPS\"}]").andExpect(status().isConflict());
    }
}
