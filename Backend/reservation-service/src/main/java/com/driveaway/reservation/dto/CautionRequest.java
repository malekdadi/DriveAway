package com.driveaway.reservation.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

/** Modification de la caution : corps JSON { "caution": 600.00 }. */
public record CautionRequest(
        @Schema(example = "600.00", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "caution obligatoire")
        @DecimalMin(value = "0.00", message = "la caution ne peut pas être négative")
        @DecimalMax(value = "100000", message = "caution trop élevée (100 000 DT maximum)") BigDecimal caution
) {
}
