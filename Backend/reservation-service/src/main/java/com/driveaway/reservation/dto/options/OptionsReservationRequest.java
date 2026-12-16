package com.driveaway.reservation.dto.options;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import java.util.List;

@Schema(description = "Liste complète des options de la réservation (remplace la précédente ; liste vide = aucune option)")
public record OptionsReservationRequest(
        @NotNull(message = "options obligatoire (liste vide pour tout retirer)") @Valid List<OptionChoixRequest> options
) {
}
