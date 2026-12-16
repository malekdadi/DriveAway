package com.driveaway.reservation.service;

import com.driveaway.reservation.service.OptionService.Occupation;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class OptionCalculTest {

    private static final LocalDate J = LocalDate.of(2027, 3, 1);

    private static LocalDate j(int n) {
        return J.plusDays(n);
    }

    @Test
    void picUtilisation_reservationsQuiNeSeTouchentPas_neSAdditionnentPas() {
        // A du 1 au 2 (1 siège), B du 3 au 4 (1 siège) : jamais plus d'un siège le même jour
        List<Occupation> occ = List.of(new Occupation(j(1), j(2), 1), new Occupation(j(3), j(4), 1));
        assertThat(OptionService.picUtilisation(occ, j(1), j(4))).isEqualTo(1);
    }

    @Test
    void picUtilisation_chevauchement_additionneLeJourCommun() {
        List<Occupation> occ = List.of(new Occupation(j(1), j(3), 2), new Occupation(j(3), j(5), 1));
        assertThat(OptionService.picUtilisation(occ, j(1), j(5))).isEqualTo(3);
        // Si on ne regarde que les jours 4 et 5, seul B compte
        assertThat(OptionService.picUtilisation(occ, j(4), j(5))).isEqualTo(1);
    }

    @Test
    void picUtilisation_finUnJourEtDebutLeLendemain_pasDeChevauchement() {
        List<Occupation> occ = List.of(new Occupation(j(1), j(2), 1), new Occupation(j(2).plusDays(1), j(6), 1));
        assertThat(OptionService.picUtilisation(occ, j(1), j(6))).isEqualTo(1);
    }

    @Test
    void picUtilisation_aucuneOccupation_zero() {
        assertThat(OptionService.picUtilisation(List.of(), j(1), j(6))).isZero();
    }

    @Test
    void montantLigne_prixParJourFoisQuantite() {
        // Siège bébé 4/j, 5 jours, 2 sièges = 40
        assertThat(OptionService.montantLigne(new BigDecimal("4.00"), new BigDecimal("40.00"), 5, 2))
                .isEqualByComparingTo("40.00");
    }

    @Test
    void montantLigne_plafondParUnitePourLesLonguesLocations() {
        // GPS 5/j sur 20 jours = 100, plafonné à 50
        assertThat(OptionService.montantLigne(new BigDecimal("5.00"), new BigDecimal("50.00"), 20, 1))
                .isEqualByComparingTo("50.00");
        // Sans plafond : 15/j × 20 jours
        assertThat(OptionService.montantLigne(new BigDecimal("15.00"), null, 20, 1))
                .isEqualByComparingTo("300.00");
    }

    @Test
    void age_calculeALaDateDeDebut() {
        LocalDate naissance = LocalDate.of(2006, 3, 10);
        assertThat(OptionService.age(naissance, LocalDate.of(2027, 3, 9))).isEqualTo(20);
        assertThat(OptionService.age(naissance, LocalDate.of(2027, 3, 10))).isEqualTo(21);
    }
}
