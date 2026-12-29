package com.driveaway.reservation.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;

/** Départ effectif du véhicule (le contrat doit déjà être signé électroniquement). */
public record DepartRequest(
        @Schema(example = "2027-01-10",
                description = "Ignoré : la date de signature est celle de la signature électronique (gardé pour compatibilité)")
        LocalDate dateSignature,
        @Schema(example = "2027-01-10", description = "Facultatif : aujourd'hui par défaut")
        LocalDate dateDebutEffective,
        @Schema(example = "15000", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "kilométrage au départ obligatoire")
        @Min(value = 0, message = "le kilométrage ne peut pas être négatif")
        @Max(value = 1_000_000, message = "kilométrage trop élevé (1 000 000 km maximum)") Integer kilometrageDepart
) {
}
