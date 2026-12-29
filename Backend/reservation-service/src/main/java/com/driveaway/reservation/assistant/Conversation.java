package com.driveaway.reservation.assistant;

import com.anthropic.models.beta.messages.BetaMessageParam;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Conversation d'un client avec l'assistant. L'historique n'est jamais modifié, seulement complété
 * (les réponses de Claude sont renvoyées telles quelles, ce que l'API exige pour son raisonnement).
 */
public class Conversation {

    private final String id;
    private final Long clientId;
    private final List<BetaMessageParam> messages = new ArrayList<>();
    private int messagesClient;
    private Proposition proposition;
    private Map<Long, BigDecimal> tarifs = Map.of();
    private Instant derniereActivite = Instant.now();

    public Conversation(String id, Long clientId) {
        this.id = id;
        this.clientId = clientId;
    }

    public String id() {
        return id;
    }

    public Long clientId() {
        return clientId;
    }

    List<BetaMessageParam> messages() {
        return messages;
    }

    /** Retire les messages ajoutés depuis {@code taille} (tour interrompu par une erreur de l'IA). */
    void revenirA(int taille) {
        while (messages.size() > taille) {
            messages.remove(messages.size() - 1);
        }
    }

    int messagesClient() {
        return messagesClient;
    }

    void compterMessageClient() {
        messagesClient++;
    }

    /** Les tarifs officiels remplacent toujours ceux affichés au client (utiles si facturation-service est arrêté). */
    void tarifs(Map<Long, BigDecimal> affiches, Map<Long, BigDecimal> officiels) {
        Map<Long, BigDecimal> t = new HashMap<>(tarifs);
        if (affiches != null) {
            affiches.forEach((id, prix) -> {
                if (prix != null) {
                    t.put(id, prix);
                }
            });
        }
        t.putAll(officiels);
        tarifs = t;
    }

    /** Véhicule du catalogue officiel sans tarif : il n'est pas réservable. */
    boolean sansTarif(Long vehiculeId) {
        return tarifs.containsKey(vehiculeId) && tarifs.get(vehiculeId) == null;
    }

    /** Prix du catalogue pour ce véhicule, null s'il est inconnu ou invalide. */
    BigDecimal tarif(Long vehiculeId) {
        BigDecimal prix = tarifs.get(vehiculeId);
        return prix != null && prix.signum() > 0 ? prix : null;
    }

    public Proposition proposition() {
        return proposition;
    }

    void proposer(Proposition p) {
        this.proposition = p;
    }

    Proposition retirerProposition() {
        Proposition p = proposition;
        proposition = null;
        return p;
    }

    Instant derniereActivite() {
        return derniereActivite;
    }

    void toucher() {
        derniereActivite = Instant.now();
    }
}
