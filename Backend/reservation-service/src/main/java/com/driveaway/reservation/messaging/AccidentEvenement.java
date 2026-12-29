package com.driveaway.reservation.messaging;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Message JSON publié sur "accident.declare". Les champs destinataire, titre, message, type et sourceService
 * sont ceux que notification-service affiche tels quels dans la cloche de l'admin.
 */
public record AccidentEvenement(
        String evenement,
        String destinataire,
        String titre,
        String message,
        String type,
        String sourceService,
        Long dossierId,
        Long reservationId,
        Long clientId,
        Long vehiculeId,
        LocalDate dateAccident,
        boolean blesses,
        boolean roulable,
        LocalDateTime date
) {
}
