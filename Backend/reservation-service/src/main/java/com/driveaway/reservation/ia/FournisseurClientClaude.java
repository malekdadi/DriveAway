package com.driveaway.reservation.ia;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Client Claude partagé par les fonctions d'IA (permis, état des lieux).
 * Créé au premier appel : le service démarre même sans identifiants Anthropic
 * (ANTHROPIC_API_KEY, ou la connexion {@code ant auth login}).
 */
@Component
public class FournisseurClientClaude {

    /** Les identifiants Anthropic sont absents ou invalides. */
    public static class ClaudeNonConfigureException extends RuntimeException {
        ClaudeNonConfigureException(Throwable cause) {
            super("Identifiants Anthropic absents ou invalides", cause);
        }
    }

    private volatile AnthropicClient client;

    @Autowired
    public FournisseurClientClaude() {
    }

    /** Pour les tests : client fourni (faux serveur, adresse fermée...). */
    public FournisseurClientClaude(AnthropicClient client) {
        this.client = client;
    }

    public AnthropicClient client() {
        AnthropicClient c = client;
        if (c == null) {
            synchronized (this) {
                c = client;
                if (c == null) {
                    try {
                        // Analyse de plusieurs photos : jusqu'à quelques dizaines de secondes
                        c = AnthropicOkHttpClient.builder().fromEnv().timeout(Duration.ofSeconds(180)).build();
                    } catch (RuntimeException e) {
                        throw new ClaudeNonConfigureException(e);
                    }
                    client = c;
                }
            }
        }
        return c;
    }

    @PreDestroy
    void fermer() {
        if (client != null) {
            client.close();
        }
    }
}
