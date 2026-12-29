package com.driveaway.reservation.dto.accident;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDate;
import java.util.List;

@Schema(description = "Fiche pré-remplie à partir du récit. Rien n'est enregistré : le client la vérifie puis l'envoie.")
public record FicheAccidentResponse(
        @Schema(description = "false : IA arrêtée, le lieu et les dégâts sont à écrire à la main") boolean iaDisponible,
        @Schema(description = "null si le récit ne le dit pas") LocalDate dateAccident,
        String lieu,
        List<String> degats,
        Boolean blesses,
        @Schema(description = "La voiture roule encore") Boolean roulable,
        @Schema(description = "Ce qu'il manque dans le récit") List<String> questions,
        @Schema(description = "Date impossible (hors de la location), sinon null") String alerte
) {
}
