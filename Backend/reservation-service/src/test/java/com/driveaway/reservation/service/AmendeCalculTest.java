package com.driveaway.reservation.service;

import com.driveaway.reservation.exception.BadRequestException;
import com.driveaway.reservation.exception.ConflictException;
import com.driveaway.reservation.model.Contrat;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AmendeCalculTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', nullValues = "?", value = {
            "60,000 DT|60.00", "60.000 DT|60.00", "60 DT|60.00", "1 250,500 TND|1250.50", "1.250,500|1250.50",
            "Montant : 40,5 dinars.|40.50", "''|?", "gratuit|?", "0 DT|?"})
    void montantImprime(String imprime, BigDecimal attendu) {
        assertThat(AmendeService.montant(imprime)).isEqualTo(attendu);
    }

    @Test
    void memeNumeroEcritAutrement() {
        assertThat(AmendeService.cle("PV-2026 004512")).isEqualTo(AmendeService.cle("pv2026004512"));
        assertThat(AmendeService.cle("123 تونس 4567")).isEqualTo("123تونس4567");
    }

    @Test
    void responsable_jamaisChoisiAuHasard() {
        Contrat ali = new Contrat();
        ali.setIdContrat(1L);
        Contrat sarra = new Contrat();
        sarra.setIdContrat(2L);
        assertThat(AmendeService.responsable(List.of(), null)).isNull();
        assertThat(AmendeService.responsable(List.of(ali), null)).isSameAs(ali);
        assertThat(AmendeService.responsable(List.of(ali, sarra), 2L)).isSameAs(sarra);
        assertThatThrownBy(() -> AmendeService.responsable(List.of(ali, sarra), null)).isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> AmendeService.responsable(List.of(ali), 2L)).isInstanceOf(BadRequestException.class);
    }
}
