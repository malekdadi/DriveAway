package com.driveaway.reservation.service;

import com.driveaway.reservation.config.EtatDesLieuxProperties;
import com.driveaway.reservation.ia.AnalyseDommages;
import com.driveaway.reservation.ia.AnalyseDommages.DommageVu;
import com.driveaway.reservation.model.DommageConstate;
import com.driveaway.reservation.model.GraviteDommage;
import com.driveaway.reservation.model.TypeDommage;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Chiffrage des dommages et retenue sur la caution (sans base ni IA). */
class EtatDesLieuxCalculTest {

    static final EtatDesLieuxProperties GRILLE = new EtatDesLieuxProperties(
            new BigDecimal("80"), new BigDecimal("250"), new BigDecimal("800"), 6, 1500);

    static DommageVu vu(TypeDommage type, GraviteDommage gravite, int photo) {
        return new DommageVu(type, gravite, "portière avant gauche", "rayure de 10 cm", photo);
    }

    static DommageConstate dommage(String montant, boolean ecarte) {
        return new DommageConstate(TypeDommage.RAYURE, GraviteDommage.LEGERE, null, null, 1,
                new BigDecimal(montant), ecarte);
    }

    @Test
    void chiffrer_prixSelonLaGravite() {
        AnalyseDommages analyse = new AnalyseDommages(true, List.of(
                vu(TypeDommage.RAYURE, GraviteDommage.LEGERE, 1),
                vu(TypeDommage.BOSSE, GraviteDommage.MOYENNE, 2),
                vu(TypeDommage.VITRE, GraviteDommage.GRAVE, 3)), "");
        List<DommageConstate> d = EtatDesLieuxService.chiffrer(analyse, 3, GRILLE);
        assertThat(d).extracting(DommageConstate::getMontant)
                .containsExactly(new BigDecimal("80.00"), new BigDecimal("250.00"), new BigDecimal("800.00"));
        assertThat(d).noneMatch(DommageConstate::isEcarte);
    }

    @Test
    void chiffrer_ignoreLesEntreesIncompletes_etLesNumerosDePhotoInvalides() {
        AnalyseDommages analyse = new AnalyseDommages(true, Arrays.asList(
                null,
                new DommageVu(null, GraviteDommage.LEGERE, "x", "y", 1),
                vu(TypeDommage.PNEU, GraviteDommage.GRAVE, 7)), "");
        List<DommageConstate> d = EtatDesLieuxService.chiffrer(analyse, 2, GRILLE);
        assertThat(d).singleElement().satisfies(x -> {
            assertThat(x.getType()).isEqualTo(TypeDommage.PNEU);
            assertThat(x.getPhotoRetour()).isNull();
        });
        assertThat(EtatDesLieuxService.chiffrer(new AnalyseDommages(true, null, ""), 2, GRILLE)).isEmpty();
    }

    @Test
    void calculer_retenueLimiteeALaCaution_etResteAPayer() {
        var m = EtatDesLieuxService.calculer(List.of(dommage("250", false), dommage("800", false)),
                new BigDecimal("1000"));
        assertThat(m.total()).isEqualByComparingTo("1050");
        assertThat(m.retenue()).isEqualByComparingTo("1000");
        assertThat(m.reste()).isEqualByComparingTo("50");
    }

    @Test
    void calculer_dommageEcarteNonFacture() {
        var m = EtatDesLieuxService.calculer(List.of(dommage("250", false), dommage("800", true)),
                new BigDecimal("1000"));
        assertThat(m.total()).isEqualByComparingTo("250");
        assertThat(m.retenue()).isEqualByComparingTo("250");
        assertThat(m.reste()).isEqualByComparingTo("0");
    }

    @Test
    void calculer_aucunDommage_cautionRendueEnEntier() {
        var m = EtatDesLieuxService.calculer(List.of(), new BigDecimal("1000"));
        assertThat(m.total()).isEqualByComparingTo("0");
        assertThat(m.retenue()).isEqualByComparingTo("0");
    }
}
