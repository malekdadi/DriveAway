package com.driveaway.reservation.dto.amende;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.LocalDate;

public record AmendeRequest(
        @Schema(example = "PV-2026-004512") @NotBlank(message = "numéro du PV obligatoire")
        @Size(max = 50, message = "numéro du PV trop long")
        @Pattern(regexp = "\\s*|.*\\p{N}.*", message = "numéro du PV invalide : il contient au moins un chiffre") String numeroPv,
        @Schema(example = "TU-1234-AB") @NotBlank(message = "plaque obligatoire")
        @Size(max = 30, message = "plaque trop longue")
        @Pattern(regexp = "\\s*|.*\\p{N}.*", message = "plaque invalide : elle contient au moins un chiffre") String immatriculation,
        @Schema(example = "2027-01-12") @NotNull(message = "date de l'infraction obligatoire") LocalDate dateInfraction,
        @Schema(example = "60.00") @NotNull(message = "montant obligatoire")
        @DecimalMin(value = "0.01", message = "montant doit être > 0")
        @DecimalMax(value = "10000", message = "montant trop élevé : vérifiez le PV") BigDecimal montant,
        @Schema(example = "Excès de vitesse") @Size(max = 200, message = "motif trop long") String motif,
        @Schema(description = "Seulement si deux clients ont eu la voiture ce jour-là : le contrat choisi par l'agent")
        Long contratId
) {
}
