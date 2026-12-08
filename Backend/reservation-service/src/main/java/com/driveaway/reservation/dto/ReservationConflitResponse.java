package com.driveaway.reservation.dto;

/** Réponse de GET /api/reservations/conflits, format attendu par maintenance-service. */
public record ReservationConflitResponse(
        Long reservationId,
        Long vehiculeId,
        boolean enConflit,
        String message
) {
}
