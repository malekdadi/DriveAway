package com.driveaway.reservation.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

public record ContratRequest(
        @Schema(example = "1", requiredMode = Schema.RequiredMode.REQUIRED,
                description = "Id d'une réservation CONFIRMEE")
        @NotNull(message = "reservation_id obligatoire") Long reservationId,
        @Schema(example = "500.00", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "caution obligatoire")
        @DecimalMin(value = "0.00", message = "caution doit être >= 0") BigDecimal caution
) {
}
