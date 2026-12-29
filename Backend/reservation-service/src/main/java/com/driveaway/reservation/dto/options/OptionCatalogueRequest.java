package com.driveaway.reservation.dto.options;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

@Schema(description = "Création ou modification d'une option du catalogue")
public record OptionCatalogueRequest(
        @Schema(example = "Siège bébé") @NotBlank(message = "nom de l'option obligatoire")
        @Size(max = 100, message = "nom de l'option trop long (100 caractères maximum)") String libelle,
        @Schema(example = "4.00") @NotNull(message = "prix par jour obligatoire")
        @DecimalMin(value = "0.00", message = "le prix ne peut pas être négatif")
        @DecimalMax(value = "10000", message = "prix trop élevé (10 000 DT maximum)") BigDecimal prixJournalier,
        @Schema(example = "40.00", description = "Prix maximal d'une unité pour toute la location (facultatif)")
        @DecimalMin(value = "0.00", message = "le plafond ne peut pas être négatif")
        @DecimalMax(value = "100000", message = "plafond trop élevé (100 000 DT maximum)") BigDecimal plafond,
        @Schema(example = "3") @NotNull(message = "quantité maximale obligatoire")
        @Min(value = 1, message = "la quantité maximale est au moins 1")
        @Max(value = 20, message = "quantité maximale trop élevée (20 au plus)") Integer quantiteMax,
        @Schema(example = "true", description = "Équipement physique compté par agence") boolean stockLimite,
        @Schema(example = "false", description = "Chaque unité est un conducteur (identité + âge)") boolean conducteurRequis,
        @Schema(example = "true") Boolean actif
) {
}
