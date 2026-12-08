package com.driveaway.reservation.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;

/** Prolongation d'une réservation : seule la nouvelle date de fin est demandée. */
public record ProlongationRequest(
        @Schema(example = "2027-01-20", requiredMode = Schema.RequiredMode.REQUIRED,
                description = "Doit être postérieure à la date de fin actuelle")
        @NotNull(message = "nouvelle_date_fin obligatoire") LocalDate nouvelleDateFin
) {
}
