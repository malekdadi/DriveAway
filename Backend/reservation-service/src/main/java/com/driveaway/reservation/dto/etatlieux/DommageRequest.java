package com.driveaway.reservation.dto.etatlieux;

import com.driveaway.reservation.model.GraviteDommage;
import com.driveaway.reservation.model.TypeDommage;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(description = "Dommage constaté par l'agent (le prix vient de la grille, selon la gravité)")
public record DommageRequest(
        @NotNull(message = "type obligatoire") TypeDommage type,
        @NotNull(message = "gravite obligatoire") GraviteDommage gravite,
        @Schema(example = "Portière avant gauche")
        @Size(max = 150, message = "emplacement trop long (150 caractères maximum)") String emplacement
) {
}
