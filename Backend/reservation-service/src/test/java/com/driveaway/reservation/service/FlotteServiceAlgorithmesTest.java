package com.driveaway.reservation.service;

import com.driveaway.reservation.config.ReequilibrageProperties;
import com.driveaway.reservation.dto.flotte.EtatFlotteResponse.BilanAgence;
import com.driveaway.reservation.dto.flotte.EtatFlotteResponse.SuggestionTransfert;
import com.driveaway.reservation.dto.flotte.TransfertObligatoire;
import com.driveaway.reservation.model.Reservation;
import com.driveaway.reservation.model.StatutAgence;
import com.driveaway.reservation.model.StatutReservation;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class FlotteServiceAlgorithmesTest {

    private static final LocalDate J = LocalDate.of(2026, 12, 15);   // "aujourd'hui"
    private static final long TUNIS = 1, SOUSSE = 2, SFAX = 3;
    private static final ReequilibrageProperties PROPS =
            new ReequilibrageProperties(14, new BigDecimal("30"), new BigDecimal("60"), 5, 3, 2);

    @Test
    void positionLeSoir_suitLesRetoursEtLesDeparts() {
        // Véhicule 7 : Tunis -> Sousse du J+1 au J+3
        List<FlotteService.Periode> p = FlotteService.periodesParVehicule(
                List.of(res(1, 7, TUNIS, SOUSSE, J.plusDays(1), J.plusDays(3), StatutReservation.CONFIRMEE)), J)
                .get(7L);

        assertThat(FlotteService.positionLeSoir(p, J)).isEqualTo(TUNIS);             // avant : à l'agence de retrait
        assertThat(FlotteService.positionLeSoir(p, J.plusDays(1))).isNull();         // parti
        assertThat(FlotteService.positionLeSoir(p, J.plusDays(2))).isNull();         // en location
        assertThat(FlotteService.positionLeSoir(p, J.plusDays(3))).isEqualTo(SOUSSE); // rendu
    }

    @Test
    void positionLeSoir_vehiculeEnRetardResteEnLocation() {
        // Fin prévue J-2 mais pas rendu (CONFIRMEE) : considéré comme rentrant aujourd'hui seulement
        List<FlotteService.Periode> p = FlotteService.periodesParVehicule(
                List.of(res(1, 7, TUNIS, SOUSSE, J.minusDays(5), J.minusDays(2), StatutReservation.CONFIRMEE)), J)
                .get(7L);
        assertThat(FlotteService.positionLeSoir(p, J.minusDays(1))).isNull();
        assertThat(FlotteService.positionLeSoir(p, J)).isEqualTo(SOUSSE);
    }

    @Test
    void transferts_detecteUnVehiculeRenduDansLaMauvaiseAgence() {
        List<Reservation> rs = List.of(
                res(1, 7, TUNIS, SOUSSE, J.minusDays(4), J.minusDays(1), StatutReservation.TERMINEE),
                res(2, 7, TUNIS, TUNIS, J.plusDays(2), J.plusDays(4), StatutReservation.CONFIRMEE),
                // véhicule 8 : enchaîne dans la même agence -> pas de transfert
                res(3, 8, SFAX, SFAX, J.plusDays(1), J.plusDays(2), StatutReservation.CONFIRMEE),
                res(4, 8, SFAX, SFAX, J.plusDays(5), J.plusDays(6), StatutReservation.CONFIRMEE));

        List<TransfertObligatoire> t = FlotteService.transferts(rs, J, J.plusDays(14), 2);

        assertThat(t).hasSize(1);
        TransfertObligatoire tr = t.get(0);
        assertThat(tr.vehiculeId()).isEqualTo(7);
        assertThat(tr.agenceDepartId()).isEqualTo(SOUSSE);
        assertThat(tr.agenceArriveeId()).isEqualTo(TUNIS);
        assertThat(tr.avantLe()).isEqualTo(J.plusDays(2));
        assertThat(tr.reservationSuivanteId()).isEqualTo(2);
        assertThat(tr.joursRestants()).isEqualTo(2);
        assertThat(tr.urgent()).isTrue();
    }

    @Test
    void transferts_ignoreLesDepartsHorsHorizon() {
        List<Reservation> rs = List.of(
                res(1, 7, TUNIS, SOUSSE, J.minusDays(4), J.minusDays(1), StatutReservation.TERMINEE),
                res(2, 7, TUNIS, TUNIS, J.plusDays(20), J.plusDays(22), StatutReservation.CONFIRMEE));
        assertThat(FlotteService.transferts(rs, J, J.plusDays(14), 2)).isEmpty();
    }

    @Test
    void bilan_classeLesAgencesEtSuggereDesTransferts() {
        List<Reservation> rs = List.of(
                // 4 véhicules rendus à Sousse, aucun départ prévu de Sousse -> EXCEDENT
                res(1, 11, TUNIS, SOUSSE, J.minusDays(5), J.minusDays(1), StatutReservation.TERMINEE),
                res(2, 12, TUNIS, SOUSSE, J.minusDays(5), J.minusDays(1), StatutReservation.TERMINEE),
                res(3, 13, TUNIS, SOUSSE, J.minusDays(5), J.minusDays(1), StatutReservation.TERMINEE),
                res(4, 14, TUNIS, SOUSSE, J.minusDays(5), J.minusDays(1), StatutReservation.TERMINEE),
                // 2 départs prévus de Tunis avec des véhicules qui sont à Sousse -> Tunis en DEFICIT
                res(5, 11, TUNIS, TUNIS, J.plusDays(3), J.plusDays(4), StatutReservation.CONFIRMEE),
                res(6, 12, TUNIS, TUNIS, J.plusDays(5), J.plusDays(6), StatutReservation.CONFIRMEE));

        List<BilanAgence> bilans = FlotteService.bilan(rs, J, 2, 3, J);   // horizon 2 jours : aucun départ
        assertThat(bilan(bilans, SOUSSE).vehiculesPresents()).isEqualTo(4);

        bilans = FlotteService.bilan(rs, J, 14, 3, J);
        BilanAgence tunis = bilan(bilans, TUNIS);
        BilanAgence sousse = bilan(bilans, SOUSSE);
        // Tunis n'a aucun véhicule le matin du J+3 : stock -1 -> DEFICIT (un véhicule suffit pour les deux locations)
        assertThat(tunis.departsPrevus()).isEqualTo(2);
        assertThat(tunis.retoursPrevus()).isEqualTo(2);
        assertThat(tunis.stockMinimumPrevu()).isEqualTo(-1);
        assertThat(tunis.statut()).isEqualTo(StatutAgence.DEFICIT);
        assertThat(sousse.stockMinimumPrevu()).isEqualTo(4);
        assertThat(sousse.statut()).isEqualTo(StatutAgence.EXCEDENT);

        // Sousse cède 1 véhicule à Tunis
        assertThat(FlotteService.suggestions(bilans)).containsExactly(new SuggestionTransfert(SOUSSE, TUNIS, 1));
    }

    @Test
    void suggestions_lesSurplusComblentLesManques() {
        List<BilanAgence> bilans = List.of(
                new BilanAgence(TUNIS, 0, 0, 3, -3, StatutAgence.DEFICIT),
                new BilanAgence(SOUSSE, 4, 0, 0, 4, StatutAgence.EXCEDENT),
                new BilanAgence(SFAX, 1, 0, 0, 1, StatutAgence.EQUILIBRE));

        List<SuggestionTransfert> s = FlotteService.suggestions(bilans);

        assertThat(s).containsExactly(new SuggestionTransfert(SOUSSE, TUNIS, 3));
    }

    @Test
    void statutSelonSolde() {
        assertThat(FlotteService.statutSelonSolde(-1, 3)).isEqualTo(StatutAgence.DEFICIT);
        assertThat(FlotteService.statutSelonSolde(0, 3)).isEqualTo(StatutAgence.EQUILIBRE);
        assertThat(FlotteService.statutSelonSolde(2, 3)).isEqualTo(StatutAgence.EQUILIBRE);
        assertThat(FlotteService.statutSelonSolde(3, 3)).isEqualTo(StatutAgence.EXCEDENT);
    }

    @Test
    void fraisAllerSimple_bonusForfaitOuMajoration() {
        BigDecimal location = new BigDecimal("400.00");
        assertThat(FlotteService.calculerFraisAllerSimple(StatutAgence.DEFICIT, location, PROPS))
                .isEqualByComparingTo("-20.00");   // 5 % de bonus
        assertThat(FlotteService.calculerFraisAllerSimple(StatutAgence.EQUILIBRE, location, PROPS))
                .isEqualByComparingTo("30.00");
        assertThat(FlotteService.calculerFraisAllerSimple(StatutAgence.EXCEDENT, location, PROPS))
                .isEqualByComparingTo("60.00");
    }

    private static BilanAgence bilan(List<BilanAgence> bilans, long agenceId) {
        return bilans.stream().filter(b -> b.agenceId() == agenceId).findFirst().orElseThrow();
    }

    private static Reservation res(long id, long vehiculeId, long retrait, long retour,
                                   LocalDate debut, LocalDate fin, StatutReservation statut) {
        Reservation r = new Reservation();
        r.setIdReservation(id);
        r.setVehiculeId(vehiculeId);
        r.setAgenceRetraitId(retrait);
        r.setAgenceRetourId(retour);
        r.setDateDebut(debut);
        r.setDateFin(fin);
        r.setStatut(statut);
        return r;
    }
}
