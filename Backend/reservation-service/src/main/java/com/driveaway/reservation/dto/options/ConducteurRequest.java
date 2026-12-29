package com.driveaway.reservation.dto.options;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

@Schema(description = "Conducteur supplémentaire")
public record ConducteurRequest(
        @Schema(example = "Ali Ben Salah") @NotBlank(message = "nom du conducteur obligatoire")
        @Size(max = 100, message = "nom du conducteur trop long (100 caractères maximum)")
        @Pattern(regexp = "[\\p{L}\\p{M} .'’-]*", message = "nom du conducteur : lettres seulement") String nomComplet,
        @Schema(example = "1998-05-20") @NotNull(message = "date de naissance obligatoire")
        @Past(message = "date de naissance invalide") LocalDate dateNaissance,
        @Schema(example = "TN-123456") @Size(max = 40, message = "numéro de permis trop long (40 caractères maximum)")
        @Pattern(regexp = "[\\p{L}\\p{N} /-]*", message = "numéro de permis : lettres et chiffres seulement") String numeroPermis
) {
}
