package com.driveaway.reservation.dto.accident;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.List;

@Schema(description = "Fiche vérifiée par le client")
public record DeclarationAccidentRequest(
        @Schema(example = "Accident hier à Sousse, pare-choc cassé, pas de blessé")
        @NotBlank(message = "racontez l'accident")
        @Size(max = 2000, message = "récit trop long (2000 caractères maximum)") String recit,
        @Schema(example = "2027-01-11") @NotNull(message = "jour de l'accident obligatoire") LocalDate dateAccident,
        @Schema(example = "Sousse") @NotBlank(message = "lieu obligatoire")
        @Size(max = 200, message = "lieu trop long (200 caractères maximum)")
        @Pattern(regexp = "(?s)\\s*|.*\\p{L}{2,}.*", message = "écrivez le lieu avec des mots") String lieu,
        @Schema(example = "[\"pare-choc cassé\"]") @NotEmpty(message = "indiquez au moins un dégât")
        @Size(max = 10, message = "10 dégâts au maximum")
        List<@NotBlank(message = "dégât vide") @Size(max = 150, message = "dégât trop long")
                @Pattern(regexp = "(?s)\\s*|.*\\p{L}{2,}.*", message = "décrivez les dégâts avec des mots") String> degats,
        @Schema(example = "false") @NotNull(message = "indiquez s'il y a des blessés") Boolean blesses,
        @Schema(example = "true") @NotNull(message = "indiquez si la voiture roule encore") Boolean roulable
) {
}
