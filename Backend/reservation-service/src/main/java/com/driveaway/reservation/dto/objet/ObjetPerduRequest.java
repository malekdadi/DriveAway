package com.driveaway.reservation.dto.objet;

import com.driveaway.reservation.model.CategorieObjet;
import com.driveaway.reservation.model.CouleurObjet;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record ObjetPerduRequest(
        @Schema(example = "Lunettes noires oubliées dans la Clio") @NotBlank(message = "décrivez l'objet")
        @Size(max = 500, message = "description trop longue (500 caractères maximum)")
        @Pattern(regexp = "(?s)\\s*|.*\\p{L}{2,}.*", message = "décrivez l'objet avec des mots") String description,
        @NotNull(message = "type d'objet obligatoire") CategorieObjet categorie,
        @Schema(description = "null : inconnue") CouleurObjet couleur
) {
}
