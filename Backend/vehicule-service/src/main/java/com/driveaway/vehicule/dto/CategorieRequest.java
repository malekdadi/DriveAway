package com.driveaway.vehicule.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(description = "Data used to create or update a category")
public record CategorieRequest(

        @Schema(description = "Category name", example = "SUV")
        @NotBlank(message = "Le nom de la catégorie est obligatoire")
        @Size(min = 2, max = 100, message = "Le nom doit contenir entre 2 et 100 caractères")
        @Pattern(regexp = "^[\\p{L}\\p{M}][\\p{L}\\p{M}\\s'’\\-&]{1,99}$",
                message = "Le nom de la catégorie ne doit contenir que des lettres")
        String nom,

        @Schema(description = "Category description", example = "Sport Utility Vehicle")
        @Size(max = 500, message = "La description ne doit pas dépasser 500 caractères")
        String description,

        @Schema(description = "Active status", example = "true")
        @NotNull(message = "Le statut est obligatoire")
        Boolean statut
) {
}
