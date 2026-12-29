package com.driveaway.reservation.messaging;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Message JSON publié sur "attente.proposition". Les champs destinataire, titre, message, type et
 * sourceService sont ceux que notification-service affiche tels quels dans la cloche du client.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)   // sans email connu, notification-service met son destinataire par défaut
public record PropositionEvenement(
        String evenement,
        String destinataire,
        String titre,
        String message,
        String type,
        String sourceService,
        Long demandeId,
        Long clientId,
        List<Long> vehiculeIds,
        LocalDate dateDebut,
        LocalDate dateFin,
        LocalDateTime expireA,
        LocalDateTime date
) {
}
