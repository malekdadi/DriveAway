package com.driveaway.reservation.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.math.BigDecimal;
import java.util.Map;

/**
 * Assistant de réservation (section "driveaway.assistant" de application.yml).
 *
 * @param prixJournalierParCategorie prix par jour proposé par l'assistant, selon la catégorie du véhicule
 *                                   (vehicule-service ne renvoie pas de prix)
 * @param dureeConversationMinutes   une conversation sans message pendant ce délai est oubliée
 * @param messagesMaxParConversation au-delà, il faut commencer une nouvelle conversation
 * @param outilsMaxParMessage        nombre maximum d'appels d'outils pour répondre à un message
 */
@ConfigurationProperties(prefix = "driveaway.assistant")
public record AssistantProperties(
        Map<String, BigDecimal> prixJournalierParCategorie,
        @DefaultValue("60") int dureeConversationMinutes,
        @DefaultValue("30") int messagesMaxParConversation,
        @DefaultValue("12") int outilsMaxParMessage
) {
    /** Prix par jour d'une catégorie (sans tenir compte des majuscules), null si inconnue. */
    public BigDecimal prixPour(String categorie) {
        if (categorie == null || prixJournalierParCategorie == null) {
            return null;
        }
        return prixJournalierParCategorie.entrySet().stream()
                .filter(e -> e.getKey().equalsIgnoreCase(categorie.trim()))
                .map(Map.Entry::getValue)
                .findFirst().orElse(null);
    }
}
