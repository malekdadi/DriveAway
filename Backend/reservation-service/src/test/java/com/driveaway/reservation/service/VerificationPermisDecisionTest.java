package com.driveaway.reservation.service;

import com.driveaway.reservation.ia.PermisLu;
import com.driveaway.reservation.model.StatutVerificationPermis;
import com.driveaway.reservation.service.VerificationPermisService.Attendu;
import com.driveaway.reservation.service.VerificationPermisService.Decision;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Règles de décision sur un permis déjà lu par l'IA (sans base ni appel à l'IA). */
class VerificationPermisDecisionTest {

    static final LocalDate DEBUT = LocalDate.of(2027, 3, 10);
    static final LocalDate FIN = LocalDate.of(2027, 3, 15);
    static final Attendu SAMI = new Attendu("Sami Ben Salah", null, null);

    static PermisLu permis(String nom, String naissance, String delivrance, String expiration) {
        return new PermisLu(true, nom, naissance, delivrance, expiration, "12/345678", List.of("B"), "");
    }

    static Decision decider(PermisLu lu, Attendu attendu) {
        return VerificationPermisService.decider(lu, attendu, DEBUT, FIN, 21);
    }

    @Test
    void permisCorrect_valide() {
        Decision d = decider(permis("BEN SALAH Sami", "1995-06-01", "2015-01-10", "2030-01-10"), SAMI);
        assertThat(d.statut()).isEqualTo(StatutVerificationPermis.VALIDE);
        assertThat(d.motifs()).isEmpty();
        assertThat(d.dateExpiration()).isEqualTo(LocalDate.of(2030, 1, 10));
    }

    @Test
    void nomDifferent_refuse() {
        Decision d = decider(permis("Karim Trabelsi", "1995-06-01", "2015-01-10", "2030-01-10"), SAMI);
        assertThat(d.statut()).isEqualTo(StatutVerificationPermis.REFUSE);
        assertThat(d.motifs()).anyMatch(m -> m.contains("ne correspond pas"));
    }

    @Test
    void permisQuiExpirePendantLaLocation_refuse() {
        Decision d = decider(permis("Sami Ben Salah", "1995-06-01", "2015-01-10", "2027-03-12"), SAMI);
        assertThat(d.statut()).isEqualTo(StatutVerificationPermis.REFUSE);
        assertThat(d.motifs()).anyMatch(m -> m.contains("expire le 2027-03-12"));
    }

    @Test
    void permisQuiExpireLeDernierJour_valide() {
        Decision d = decider(permis("Sami Ben Salah", "1995-06-01", "2015-01-10", "2027-03-15"), SAMI);
        assertThat(d.statut()).isEqualTo(StatutVerificationPermis.VALIDE);
    }

    @Test
    void conducteurDeMoinsDe21Ans_refuse() {
        // 21 ans le 2027-03-11 : encore 20 ans le jour du départ
        Decision d = decider(permis("Sami Ben Salah", "2006-03-11", "2025-01-10", "2035-01-10"), SAMI);
        assertThat(d.statut()).isEqualTo(StatutVerificationPermis.REFUSE);
        assertThat(d.motifs()).anyMatch(m -> m.contains("20 ans") && m.contains("minimum 21"));
    }

    @Test
    void permisDelivreApresLeDebut_refuse() {
        Decision d = decider(permis("Sami Ben Salah", "1995-06-01", "2027-03-11", "2037-03-11"), SAMI);
        assertThat(d.statut()).isEqualTo(StatutVerificationPermis.REFUSE);
    }

    @Test
    void naissanceEtNumeroDeclaresDifferents_refuse() {
        Attendu declare = new Attendu("Sami Ben Salah", LocalDate.of(1995, 6, 2), "99/000000");
        Decision d = decider(permis("Sami Ben Salah", "1995-06-01", "2015-01-10", "2030-01-10"), declare);
        assertThat(d.statut()).isEqualTo(StatutVerificationPermis.REFUSE);
        assertThat(d.motifs()).hasSize(2);
    }

    @Test
    void numeroDeclare_comparaisonSansPonctuation() {
        Attendu declare = new Attendu("Sami Ben Salah", LocalDate.of(1995, 6, 1), "12 345678");
        Decision d = decider(permis("Sami Ben Salah", "1995-06-01", "2015-01-10", "2030-01-10"), declare);
        assertThat(d.statut()).isEqualTo(StatutVerificationPermis.VALIDE);
    }

    @Test
    void photoIllisible_aVerifierManuellement() {
        PermisLu illisible = new PermisLu(false, "", "", "", "", "", List.of(), "photo floue");
        assertThat(decider(illisible, SAMI).statut()).isEqualTo(StatutVerificationPermis.A_VERIFIER_MANUELLEMENT);
    }

    @Test
    void dateExpirationIllisible_aVerifierManuellement() {
        Decision d = decider(permis("Sami Ben Salah", "1995-06-01", "2015-01-10", ""), SAMI);
        assertThat(d.statut()).isEqualTo(StatutVerificationPermis.A_VERIFIER_MANUELLEMENT);
    }

    @Test
    void nomDuClientInconnu_aVerifierManuellement() {
        Decision d = decider(permis("Sami Ben Salah", "1995-06-01", "2015-01-10", "2030-01-10"),
                new Attendu(null, null, null));
        assertThat(d.statut()).isEqualTo(StatutVerificationPermis.A_VERIFIER_MANUELLEMENT);
    }

    @Test
    void refusPrioritaireSurInformationManquante() {
        Decision d = decider(permis("Karim Trabelsi", "", "2015-01-10", "2030-01-10"), SAMI);
        assertThat(d.statut()).isEqualTo(StatutVerificationPermis.REFUSE);
    }

    @Test
    void simpleRemarqueDeLIa_nEmpechePasLaValidation() {
        PermisLu lu = new PermisLu(true, "Sami Ben Salah", "1995-06-01", "2015-01-10", "2030-01-10",
                "12/345678", List.of("B"), "léger reflet sur la photo");
        Decision d = decider(lu, SAMI);
        assertThat(d.statut()).isEqualTo(StatutVerificationPermis.VALIDE);
        assertThat(d.motifs()).singleElement().asString().startsWith("Remarque de l'IA");
    }

    @Test
    void memeNom_ignoreAccentsCasseOrdreEtTirets() {
        assertThat(VerificationPermisService.memeNom("Hélène Ben-Ali", "BEN ALI HELENE")).isTrue();
        assertThat(VerificationPermisService.memeNom("Sami Ben Salah", "Sami Mohamed Ben Salah")).isTrue();
        assertThat(VerificationPermisService.memeNom("Sami Ben Salah", "Sami Trabelsi")).isFalse();
        assertThat(VerificationPermisService.memeNom("", "Sami")).isFalse();
    }

    @Test
    void nomClient_luDansLesChampsDUtilisateurService() {
        assertThat(VerificationPermisService.nomClient(Map.of("prenom", "Sami", "nom", "Ben Salah")))
                .isEqualTo("Sami Ben Salah");
        assertThat(VerificationPermisService.nomClient(Map.of("firstName", "Sami", "lastName", "Ben Salah")))
                .isEqualTo("Sami Ben Salah");
        assertThat(VerificationPermisService.nomClient(Map.of("email", "x@y.tn"))).isNull();
        assertThat(VerificationPermisService.nomClient(null)).isNull();
    }
}
