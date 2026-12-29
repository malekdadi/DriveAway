package com.driveaway.reservation.dto.assistant;

import jakarta.validation.constraints.NotNull;

/** Le client confirme la réservation proposée par l'assistant. */
public record ConfirmationRequest(@NotNull(message = "clientId obligatoire") Long clientId) {
}
