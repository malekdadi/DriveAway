package com.driveaway.reservation.service;

import com.driveaway.reservation.model.Contrat;
import com.driveaway.reservation.model.Reservation;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

class SignatureCalculTest {

    @Test
    void sha256_valeurDeReference() {
        // Empreinte connue de "abc" (norme FIPS 180-2)
        assertThat(SignatureService.sha256("abc"))
                .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
    }

    @Test
    void empreinte_identiquePourLesMemesConditions() {
        assertThat(SignatureService.calculerEmpreinte(contrat()))
                .isEqualTo(SignatureService.calculerEmpreinte(contrat()))
                .hasSize(64);
    }

    @Test
    void empreinte_changeSiUneConditionEstModifiee() {
        String origine = SignatureService.calculerEmpreinte(contrat());

        Contrat caution = contrat();
        caution.setCaution(new BigDecimal("1"));
        Contrat montant = contrat();
        montant.setMontantTotal(new BigDecimal("399.99"));
        Contrat vehicule = contrat();
        vehicule.getReservation().setVehiculeId(8L);
        Contrat avenant = contrat();
        avenant.setVersionContrat(2);

        assertThat(SignatureService.calculerEmpreinte(caution)).isNotEqualTo(origine);
        assertThat(SignatureService.calculerEmpreinte(montant)).isNotEqualTo(origine);
        assertThat(SignatureService.calculerEmpreinte(vehicule)).isNotEqualTo(origine);
        assertThat(SignatureService.calculerEmpreinte(avenant)).isNotEqualTo(origine);
    }

    @Test
    void empreinte_insensibleALEcritureDesMontants() {
        // 500 et 500.00 sont le même montant : la base peut renvoyer l'un ou l'autre
        Contrat a = contrat();
        a.setCaution(new BigDecimal("500"));
        Contrat b = contrat();
        b.setCaution(new BigDecimal("500.00"));
        assertThat(SignatureService.calculerEmpreinte(a)).isEqualTo(SignatureService.calculerEmpreinte(b));
    }

    @Test
    void hacherCode_dependDuContrat() {
        assertThat(SignatureService.hacherCode(1L, "123456")).isEqualTo(SignatureService.hacherCode(1L, "123456"));
        assertThat(SignatureService.hacherCode(1L, "123456")).isNotEqualTo(SignatureService.hacherCode(2L, "123456"));
        assertThat(SignatureService.hacherCode(1L, "123456")).isNotEqualTo(SignatureService.hacherCode(1L, "123457"));
    }

    private static Contrat contrat() {
        Reservation r = new Reservation();
        r.setIdReservation(10L);
        r.setClientId(3L);
        r.setVehiculeId(7L);
        r.setAgenceRetraitId(1L);
        r.setAgenceRetourId(2L);
        r.setDateDebut(LocalDate.of(2027, 1, 10));
        r.setDateFin(LocalDate.of(2027, 1, 13));
        r.setPrixJournalier(new BigDecimal("100"));

        Contrat c = new Contrat();
        c.setReservation(r);
        c.setNumeroContrat("CTR-2027-000001");
        c.setDateFinPrevue(LocalDate.of(2027, 1, 13));
        c.setMontantTotal(new BigDecimal("400"));
        c.setCaution(new BigDecimal("500"));
        c.setSignatureDateHeure(LocalDateTime.of(2027, 1, 9, 15, 30, 0));
        c.setVersionContrat(1);
        return c;
    }
}
