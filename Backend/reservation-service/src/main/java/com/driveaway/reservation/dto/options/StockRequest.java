package com.driveaway.reservation.dto.options;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record StockRequest(
        @Schema(example = "3") @NotNull(message = "quantite obligatoire")
        @Min(value = 0, message = "quantite doit être >= 0") Integer quantite
) {
}
