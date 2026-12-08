package com.driveaway.reservation.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;

/** Signature du contrat + départ effectif du véhicule. */
public record DepartRequest(
        @Schema(example = "2027-01-10", description = "Facultatif : aujourd'hui par défaut")
        LocalDate dateSignature,
        @Schema(example = "2027-01-10", description = "Facultatif : aujourd'hui par défaut")
        LocalDate dateDebutEffective,
        @Schema(example = "15000", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "kilometrage_depart obligatoire")
        @Min(value = 0, message = "kilometrage_depart doit être >= 0") Integer kilometrageDepart
) {
}
