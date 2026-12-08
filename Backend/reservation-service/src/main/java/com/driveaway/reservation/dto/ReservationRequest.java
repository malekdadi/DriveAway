package com.driveaway.reservation.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.LocalDate;

@Schema(description = "Données d'une réservation")
public record ReservationRequest(
        @Schema(example = "1", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "client_id obligatoire") Long clientId,
        @Schema(example = "1", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "vehicule_id obligatoire") Long vehiculeId,
        @Schema(example = "1", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "agence_retrait_id obligatoire") Long agenceRetraitId,
        // Si absent : retour dans l'agence de retrait
        @Schema(example = "2", description = "Facultatif : par défaut, l'agence de retrait")
        Long agenceRetourId,
        @Schema(example = "2027-01-10", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "date_debut obligatoire") LocalDate dateDebut,
        @Schema(example = "2027-01-15", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "date_fin obligatoire") LocalDate dateFin,
        @Schema(example = "120.00", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "prix_journalier obligatoire")
        @DecimalMin(value = "0.01", message = "prix_journalier doit être > 0") BigDecimal prixJournalier
) {
}
