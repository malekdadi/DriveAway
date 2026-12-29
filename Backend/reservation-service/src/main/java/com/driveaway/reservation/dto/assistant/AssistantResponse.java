package com.driveaway.reservation.dto.assistant;

import com.driveaway.reservation.assistant.Proposition;

import java.util.List;

/**
 * Réponse de l'assistant.
 *
 * @param outilsUtilises ce que l'assistant a consulté pour répondre (transparence : prix et disponibilités
 *                       viennent des services, pas de l'IA)
 * @param proposition    réservation prête à être confirmée (null s'il n'y en a pas)
 * @param confirmation   adresse à appeler pour confirmer la proposition (null s'il n'y en a pas)
 */
public record AssistantResponse(
        String conversationId,
        String reponse,
        List<String> outilsUtilises,
        Proposition proposition,
        String confirmation
) {
}
