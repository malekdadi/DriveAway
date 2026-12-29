package com.driveaway.reservation.dto.amende;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@Schema(description = "Qui avait la voiture ce jour-là ? Vide : à la charge de l'agence. Deux : l'agent choisit.")
public record ResponsablesResponse(
        Long vehiculeId,
        String voiture,
        BigDecimal fraisDossier,
        List<Location> locations
) {
    public record Location(
            Long contratId,
            String numeroContrat,
            Long reservationId,
            Long clientId,
            LocalDate depart,
            @Schema(description = "null : voiture pas encore rendue") LocalDate retour
    ) {
    }
}
