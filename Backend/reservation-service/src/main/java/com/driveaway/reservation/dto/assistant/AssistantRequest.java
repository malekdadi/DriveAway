package com.driveaway.reservation.dto.assistant;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.Map;

@Schema(description = "Message du client à l'assistant de réservation")
public record AssistantRequest(
        @Schema(description = "Vide pour commencer une nouvelle conversation")
        String conversationId,
        @Schema(example = "1", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "clientId obligatoire") Long clientId,
        @Schema(example = "Je veux un SUV du 10 au 15 août à Tunis, pas plus de 400 DT",
                requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "message obligatoire")
        @Size(max = 2000, message = "message trop long (2000 caractères maximum)") String message,
        @Schema(description = "Facultatif : prix par jour affichés au client (id du véhicule -> DT), utilisés "
                + "seulement si le tarif officiel est indisponible. À défaut : prix par catégorie.")
        Map<Long, BigDecimal> tarifs
) {
}
