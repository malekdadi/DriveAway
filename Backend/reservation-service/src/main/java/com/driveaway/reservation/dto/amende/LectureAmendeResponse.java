package com.driveaway.reservation.dto.amende;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDate;

@Schema(description = "Fiche pré-remplie depuis la photo du PV. Rien n'est enregistré : l'agent la vérifie.")
public record LectureAmendeResponse(
        String numeroPv,
        String immatriculation,
        LocalDate dateInfraction,
        BigDecimal montant,
        String motif,
        @Schema(description = "Problème de lecture (photo floue, pas un PV, IA arrêtée), sinon null") String message
) {
    public static LectureAmendeResponse vide(String message) {
        return new LectureAmendeResponse(null, null, null, null, null, message);
    }
}
