package com.driveaway.reservation.messaging;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.LocalDateTime;

/**
 * Message JSON publié sur "objet.retrouve". Les champs destinataire, titre, message, type et sourceService
 * sont ceux que notification-service affiche tels quels dans la cloche du client.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)   // sans email connu, notification-service met son destinataire par défaut
public record ObjetEvenement(
        String evenement,
        String destinataire,
        String titre,
        String message,
        String type,
        String sourceService,
        Long objetPerduId,
        Long reservationId,
        Long clientId,
        LocalDateTime date
) {
}
