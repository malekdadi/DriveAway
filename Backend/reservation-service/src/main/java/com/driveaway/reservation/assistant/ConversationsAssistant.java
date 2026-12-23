package com.driveaway.reservation.assistant;

import com.driveaway.reservation.config.AssistantProperties;
import com.driveaway.reservation.exception.ResourceNotFoundException;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Conversations en cours, gardées en mémoire et oubliées après une période sans message.
 * (Une seule instance du service : pas besoin de stockage partagé.)
 */
@Component
public class ConversationsAssistant {

    private final Map<String, Conversation> conversations = new ConcurrentHashMap<>();
    private final AssistantProperties props;

    public ConversationsAssistant(AssistantProperties props) {
        this.props = props;
    }

    public Conversation nouvelle(Long clientId) {
        nettoyer();
        Conversation c = new Conversation(UUID.randomUUID().toString(), clientId);
        conversations.put(c.id(), c);
        return c;
    }

    /** La conversation doit appartenir au client (un client ne peut pas lire celle d'un autre). */
    public Conversation trouver(String id, Long clientId) {
        nettoyer();
        Conversation c = id == null ? null : conversations.get(id);
        if (c == null || !c.clientId().equals(clientId)) {
            throw new ResourceNotFoundException("Conversation introuvable ou expirée : " + id
                    + " (commencez une nouvelle conversation sans conversationId)");
        }
        return c;
    }

    private void nettoyer() {
        Instant limite = Instant.now().minus(Duration.ofMinutes(props.dureeConversationMinutes()));
        conversations.values().removeIf(c -> c.derniereActivite().isBefore(limite));
    }
}
