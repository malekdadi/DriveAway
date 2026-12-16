package com.driveaway.reservation.dto.options;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

@Schema(description = "Création ou modification d'une option du catalogue")
public record OptionCatalogueRequest(
        @Schema(example = "Siège bébé") @NotBlank(message = "libelle obligatoire") String libelle,
        @Schema(example = "4.00") @NotNull(message = "prix_journalier obligatoire")
        @DecimalMin(value = "0.00", message = "prix_journalier doit être >= 0") BigDecimal prixJournalier,
        @Schema(example = "40.00", description = "Prix maximal d'une unité pour toute la location (facultatif)")
        @DecimalMin(value = "0.00", message = "plafond doit être >= 0") BigDecimal plafond,
        @Schema(example = "3") @NotNull(message = "quantite_max obligatoire")
        @Min(value = 1, message = "quantite_max doit être >= 1") Integer quantiteMax,
        @Schema(example = "true", description = "Équipement physique compté par agence") boolean stockLimite,
        @Schema(example = "false", description = "Chaque unité est un conducteur (identité + âge)") boolean conducteurRequis,
        @Schema(example = "true") Boolean actif
) {
}
