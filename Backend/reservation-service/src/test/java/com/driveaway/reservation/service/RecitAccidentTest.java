package com.driveaway.reservation.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/** Règles fixes du récit d'accident, sans IA. « Aujourd'hui » est le mercredi 13 janvier 2027. */
class RecitAccidentTest {

    static final LocalDate AUJOURDHUI = LocalDate.of(2027, 1, 13);

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Accident hier à Sousse|2027-01-12", "avant-hier soir|2027-01-11", "Ce matin une moto|2027-01-13",
            "aujourd’hui|2027-01-13", "il y a 3 jours|2027-01-10", "il y a une semaine|2027-01-06",
            "lundi à Sfax|2027-01-11", "mercredi|2027-01-06", "le 10/01/2027 vers 9h|2027-01-10",
            "le 10-01-2027|2027-01-10", "2027-01-09|2027-01-09", "le 1er janvier|2027-01-01",
            "le 28 décembre|2026-12-28", "le 5/1|2027-01-05", "le 12 Février 2027|2027-02-12"})
    void dateDuRecit(String recit, LocalDate attendue) {
        assertThat(RecitAccident.date(recit, AUJOURDHUI)).isEqualTo(attendue);
    }

    @Test
    void dateAbsenteOuImpossible_null() {
        assertThat(RecitAccident.date("J'ai eu un accident", AUJOURDHUI)).isNull();
        assertThat(RecitAccident.date("le 31/02/2027", AUJOURDHUI)).isNull();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', nullValues = "?", value = {
            "pas de blessé|false", "personne n'est blessé|false", "aucun blessé|false", "sans blessés|false",
            "le motard a mal au bras|true", "mon fils est blessé|true", "une personne blessée|true",
            "aucun blessé mais l'ambulance est venue|true", "pas sûr, un passager est blessé|true",
            "J'ai eu un accident|?", "j'étais mal garé|?"})
    void blesses(String recit, Boolean attendu) {
        assertThat(RecitAccident.blesses(recit)).isEqualTo(attendu);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', nullValues = "?", value = {
            "la voiture roule encore|true", "elle ne démarre plus|false", "remorquée au garage|false",
            "je peux rouler|true", "on ne peut plus rouler|false", "je roulais pas vite|?", "phare cassé|?"})
    void roulable(String recit, Boolean attendu) {
        assertThat(RecitAccident.roulable(recit)).isEqualTo(attendu);
    }

    @Test
    void ceQuiNEstPasEcritEstEcarte() {
        String recit = "Hier à Sousse, le pare-choc est cassé";
        assertThat(RecitAccident.contient(recit, "sousse")).isTrue();
        assertThat(RecitAccident.contient(recit, "Sous")).isFalse();
        assertThat(RecitAccident.contient(recit, "")).isFalse();
        assertThat(RecitAccident.contientMots(recit, "pare-choc cassé")).isTrue();
        assertThat(RecitAccident.contientMots(recit, "portière cassée")).isFalse();
    }
}
