package com.driveaway.reservation.dto.objet;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record DescriptionObjetRequest(
        @Schema(example = "Lunettes noires oubliées dans la Clio") @NotBlank(message = "décrivez l'objet")
        @Size(max = 500, message = "description trop longue (500 caractères maximum)")
        @Pattern(regexp = "(?s)\\s*|.*\\p{L}{2,}.*", message = "décrivez l'objet avec des mots") String description
) {
}
