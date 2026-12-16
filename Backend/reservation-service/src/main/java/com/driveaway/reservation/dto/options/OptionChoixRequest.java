package com.driveaway.reservation.dto.options;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;

import java.util.List;

@Schema(description = "Une option choisie. Pour CONDUCTEUR_SUPPLEMENTAIRE, donner la liste des conducteurs (la quantité en découle).")
public record OptionChoixRequest(
        @Schema(example = "SIEGE_BEBE") @NotBlank(message = "code obligatoire") String code,
        @Schema(example = "2", description = "Facultatif : 1 par défaut") Integer quantite,
        @Valid List<ConducteurRequest> conducteurs
) {
}
