package com.driveaway.reservation.service;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class StatistiqueServiceCalculTest {

    private static final LocalDate DEC_01 = LocalDate.of(2026, 12, 1);
    private static final LocalDate DEC_31 = LocalDate.of(2026, 12, 31);

    @Test
    void joursDansPeriode_reservationEntierementDansLaPeriode() {
        // 10 au 14 décembre = 5 jours
        assertThat(StatistiqueService.joursDansPeriode(
                LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 14), DEC_01, DEC_31)).isEqualTo(5);
    }

    @Test
    void joursDansPeriode_seulsLesJoursDansLaPeriodeComptent() {
        // 28 novembre au 3 décembre : seuls 1, 2, 3 décembre comptent
        assertThat(StatistiqueService.joursDansPeriode(
                LocalDate.of(2026, 11, 28), LocalDate.of(2026, 12, 3), DEC_01, DEC_31)).isEqualTo(3);
        // 30 décembre au 5 janvier : seuls 30, 31 décembre comptent
        assertThat(StatistiqueService.joursDansPeriode(
                LocalDate.of(2026, 12, 30), LocalDate.of(2027, 1, 5), DEC_01, DEC_31)).isEqualTo(2);
    }

    @Test
    void joursDansPeriode_reservationHorsPeriode() {
        assertThat(StatistiqueService.joursDansPeriode(
                LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 5), DEC_01, DEC_31)).isZero();
    }

    @Test
    void dureeLocation_bornesIncluses() {
        assertThat(StatistiqueService.dureeLocation(DEC_01, DEC_01)).isEqualTo(1);
        assertThat(StatistiqueService.dureeLocation(DEC_01, LocalDate.of(2026, 12, 4))).isEqualTo(4);
    }

    @Test
    void pourcentage_arrondiEtCasLimites() {
        assertThat(StatistiqueService.pourcentage(18, 31)).isEqualByComparingTo("58.06");
        assertThat(StatistiqueService.pourcentage(0, 0)).isEqualByComparingTo("0");
        assertThat(StatistiqueService.pourcentage(40, 31)).isEqualByComparingTo("100");   // plafonné
        assertThat(StatistiqueService.pourcentage(new BigDecimal("250"), new BigDecimal("1000")))
                .isEqualByComparingTo("25");
    }

    @Test
    void moyenne_arrondieEtDivisionParZero() {
        assertThat(StatistiqueService.moyenne(10, 3)).isEqualByComparingTo("3.33");
        assertThat(StatistiqueService.moyenne(5, 0)).isEqualByComparingTo("0");
    }
}
