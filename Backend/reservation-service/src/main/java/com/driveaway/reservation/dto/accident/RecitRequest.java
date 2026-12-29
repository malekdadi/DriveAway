package com.driveaway.reservation.dto.accident;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record RecitRequest(
        @Schema(example = "Accident hier à Sousse, pare-choc cassé, pas de blessé")
        @NotBlank(message = "racontez l'accident")
        @Size(max = 2000, message = "récit trop long (2000 caractères maximum)")
        @Pattern(regexp = "(?s)\\s*|.*\\p{L}{2,}.*", message = "racontez l'accident avec des mots") String recit
) {
}
