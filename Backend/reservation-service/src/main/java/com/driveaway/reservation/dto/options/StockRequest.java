package com.driveaway.reservation.dto.options;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record StockRequest(
        @Schema(example = "3") @NotNull(message = "stock obligatoire")
        @Min(value = 0, message = "le stock ne peut pas être négatif")
        @Max(value = 1000, message = "stock trop élevé (1000 au plus)") Integer quantite
) {
}
