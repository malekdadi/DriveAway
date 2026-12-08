package com.driveaway.reservation.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;

/** Retour du véhicule. */
public record RetourRequest(
        @Schema(example = "2027-01-15", description = "Facultatif : aujourd'hui par défaut")
        LocalDate dateRetourEffective,
        @Schema(example = "15800", requiredMode = Schema.RequiredMode.REQUIRED,
                description = "Doit être >= kilométrage de départ")
        @NotNull(message = "kilometrage_retour obligatoire")
        @Min(value = 0, message = "kilometrage_retour doit être >= 0") Integer kilometrageRetour
) {
}
