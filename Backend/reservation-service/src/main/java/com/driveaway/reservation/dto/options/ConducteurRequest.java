package com.driveaway.reservation.dto.options;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;

@Schema(description = "Conducteur supplémentaire")
public record ConducteurRequest(
        @Schema(example = "Ali Ben Salah") @NotBlank(message = "nomComplet obligatoire") String nomComplet,
        @Schema(example = "1998-05-20") @NotNull(message = "dateNaissance obligatoire") LocalDate dateNaissance,
        @Schema(example = "TN-123456") String numeroPermis
) {
}
