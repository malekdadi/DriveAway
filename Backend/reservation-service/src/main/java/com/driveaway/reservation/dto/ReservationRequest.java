package com.driveaway.reservation.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;
import java.time.LocalDate;

@Schema(description = "Données d'une réservation")
public record ReservationRequest(
        @Schema(example = "1", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "clientId obligatoire") @Positive(message = "clientId doit être positif") Long clientId,
        @Schema(example = "1", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "vehiculeId obligatoire") @Positive(message = "vehiculeId doit être positif") Long vehiculeId,
        @Schema(example = "1", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "agenceRetraitId obligatoire") @Positive(message = "agenceRetraitId doit être positif") Long agenceRetraitId,
        // Si absent : retour dans l'agence de retrait
        @Schema(example = "2", description = "Facultatif : par défaut, l'agence de retrait")
        @Positive(message = "agenceRetourId doit être positif") Long agenceRetourId,
        @Schema(example = "2027-01-10", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "dateDebut obligatoire") LocalDate dateDebut,
        @Schema(example = "2027-01-15", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "dateFin obligatoire") LocalDate dateFin,
        @Schema(example = "120.00", description = "Prix affiché au client. Le tarif officiel de facturation-service "
                + "le remplace ; il n'est utilisé que si ce tarif est indisponible", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "prixJournalier obligatoire")
        @DecimalMin(value = "0.01", message = "prixJournalier doit être > 0")
        @DecimalMax(value = "100000.00", message = "prixJournalier invalide") BigDecimal prixJournalier,
        @Schema(example = "1", description = "Point de retrait sélectionné (facultatif)")
        @Positive(message = "pointRetraitId doit être positif") Long pointRetraitId,
        @Schema(example = "1", description = "Point de retour sélectionné (facultatif)")
        @Positive(message = "pointRetourId doit être positif") Long pointRetourId
) {
    public ReservationRequest(Long clientId, Long vehiculeId, Long agenceRetraitId, Long agenceRetourId,
                              LocalDate dateDebut, LocalDate dateFin, BigDecimal prixJournalier) {
        this(clientId, vehiculeId, agenceRetraitId, agenceRetourId, dateDebut, dateFin, prixJournalier, null, null);
    }
}
