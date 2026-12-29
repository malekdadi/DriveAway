package com.driveaway.reservation.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.LocalDate;

@Schema(description = "Données d'une réservation")
public record ReservationRequest(
        @Schema(example = "1", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "clientId obligatoire") Long clientId,
        @Schema(example = "1", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "vehiculeId obligatoire") Long vehiculeId,
        @Schema(example = "1", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "agenceRetraitId obligatoire") Long agenceRetraitId,
        // Si absent : retour dans l'agence de retrait
        @Schema(example = "2", description = "Facultatif : par défaut, l'agence de retrait")
        Long agenceRetourId,
        @Schema(example = "2027-01-10", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "dateDebut obligatoire") LocalDate dateDebut,
        @Schema(example = "2027-01-15", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "dateFin obligatoire") LocalDate dateFin,
        @Schema(example = "120.00", description = "Prix affiché au client. Le tarif officiel de facturation-service "
                + "le remplace ; il n'est utilisé que si ce tarif est indisponible", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "prixJournalier obligatoire")
        @DecimalMin(value = "0.01", message = "prixJournalier doit être > 0") BigDecimal prixJournalier
) {
}
