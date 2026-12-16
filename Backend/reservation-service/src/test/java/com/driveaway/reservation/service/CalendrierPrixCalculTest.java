package com.driveaway.reservation.service;

import com.driveaway.reservation.dto.CalendrierPrixResponse.NiveauDemande;
import com.driveaway.reservation.dto.CalendrierPrixResponse.Offre;
import com.driveaway.reservation.model.Reservation;
import com.driveaway.reservation.model.StatutReservation;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CalendrierPrixCalculTest {

    private static final LocalDate J = LocalDate.of(2027, 1, 10);

    @Test
    void estReserve_detecteLesChevauchements() {
        List<Reservation> rs = List.of(res(7, J, J.plusDays(2)));   // 10 au 12
        assertThat(CalendrierPrixService.estReserve(rs, J.minusDays(3), J.minusDays(1))).isFalse();
        assertThat(CalendrierPrixService.estReserve(rs, J.minusDays(2), J)).isTrue();         // touche le 10
        assertThat(CalendrierPrixService.estReserve(rs, J.plusDays(2), J.plusDays(5))).isTrue(); // touche le 12
        assertThat(CalendrierPrixService.estReserve(rs, J.plusDays(3), J.plusDays(5))).isFalse();
    }

    @Test
    void tauxDemande_partDesJoursVehiculesReserves() {
        // 2 véhicules connus, période de 4 jours = 8 jours-véhicules ; 3 jours réservés -> 37,5 %
        List<Reservation> flotte = List.of(res(1, J, J.plusDays(1)), res(2, J.plusDays(3), J.plusDays(9)));
        BigDecimal taux = CalendrierPrixService.tauxDemande(flotte, 2, J, J.plusDays(3));
        assertThat(taux).isEqualByComparingTo("37.50");
        assertThat(CalendrierPrixService.niveauDemande(taux)).isEqualTo(NiveauDemande.FAIBLE);
    }

    @Test
    void niveauDemande_seuils() {
        assertThat(CalendrierPrixService.niveauDemande(new BigDecimal("39.99"))).isEqualTo(NiveauDemande.FAIBLE);
        assertThat(CalendrierPrixService.niveauDemande(new BigDecimal("40"))).isEqualTo(NiveauDemande.MOYENNE);
        assertThat(CalendrierPrixService.niveauDemande(new BigDecimal("75"))).isEqualTo(NiveauDemande.FORTE);
    }

    @Test
    void meilleureOffre_moinsCherepuisMoinsDemandeePuisPlusTot() {
        Offre chere = offre(J, "500", "10");
        Offre indisponible = new Offre(J.plusDays(1), J.plusDays(5), false, "DEJA_RESERVE",
                null, null, null, null, new BigDecimal("90"), NiveauDemande.FORTE, false);
        Offre memePrixDemandeForte = offre(J.plusDays(2), "450", "80");
        Offre memePrixDemandeFaible = offre(J.plusDays(3), "450", "20");
        Offre memePrixDemandeFaiblePlusTard = offre(J.plusDays(4), "450", "20");

        assertThat(CalendrierPrixService.meilleureOffre(List.of(chere, indisponible, memePrixDemandeForte,
                memePrixDemandeFaible, memePrixDemandeFaiblePlusTard)))
                .containsSame(memePrixDemandeFaible);
        assertThat(CalendrierPrixService.meilleureOffre(List.of(indisponible))).isEmpty();
    }

    @Test
    void economiePourcent() {
        assertThat(CalendrierPrixService.economiePourcent(new BigDecimal("100"), new BigDecimal("95")))
                .isEqualByComparingTo("5");
        assertThat(CalendrierPrixService.economiePourcent(new BigDecimal("100"), new BigDecimal("110")))
                .isEqualByComparingTo("-10");
    }

    private static Offre offre(LocalDate debut, String total, String demande) {
        BigDecimal t = new BigDecimal(total);
        return new Offre(debut, debut.plusDays(4), true, null, t, BigDecimal.ZERO, t,
                CalendrierPrixService.prixParJour(t, 5), new BigDecimal(demande),
                CalendrierPrixService.niveauDemande(new BigDecimal(demande)), false);
    }

    private static Reservation res(long vehiculeId, LocalDate debut, LocalDate fin) {
        Reservation r = new Reservation();
        r.setVehiculeId(vehiculeId);
        r.setAgenceRetraitId(1L);
        r.setAgenceRetourId(1L);
        r.setDateDebut(debut);
        r.setDateFin(fin);
        r.setStatut(StatutReservation.CONFIRMEE);
        return r;
    }
}
