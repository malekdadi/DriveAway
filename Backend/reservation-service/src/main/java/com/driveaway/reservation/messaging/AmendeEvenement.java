package com.driveaway.reservation.messaging;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Message JSON publié sur "amende.recue". Les champs destinataire, titre, message, type et sourceService
 * sont ceux que notification-service affiche tels quels dans la cloche du client.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)   // sans email connu, notification-service met son destinataire par défaut
public record AmendeEvenement(
        String evenement,
        String destinataire,
        String titre,
        String message,
        String type,
        String sourceService,
        Long amendeId,
        Long reservationId,
        Long clientId,
        LocalDate dateInfraction,
        BigDecimal total,
        LocalDateTime date
) {
}
