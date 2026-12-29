package com.driveaway.reservation.dto.attente;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.List;

@Schema(description = "Voitures semblables à proposer au client (1 à 3)")
public record PropositionsRequest(
        @NotEmpty(message = "Choisissez au moins une voiture")
        @Size(max = 3, message = "Trois voitures au maximum") List<@NotNull @Valid Voiture> voitures
) {
    public record Voiture(
            @Schema(example = "6") @NotNull(message = "vehicule_id obligatoire") Long vehiculeId,
            @Schema(example = "150.00") @NotNull(message = "prix_journalier obligatoire")
            @DecimalMin(value = "0.01", message = "prix_journalier doit être > 0") BigDecimal prixJournalier
    ) {
    }
}
