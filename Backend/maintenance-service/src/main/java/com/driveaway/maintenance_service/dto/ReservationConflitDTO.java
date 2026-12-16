package com.driveaway.maintenance_service.dto;

public record ReservationConflitDTO(
        Long reservationId,
        Long vehiculeId,
        boolean enConflit,
        String message
) {}
