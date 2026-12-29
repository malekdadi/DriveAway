package com.driveaway.reservation.ia;

import com.driveaway.reservation.config.IaLocaleProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Appel de l'IA gratuite installée sur le serveur (Ollama), partagé par la lecture du permis et l'état des lieux. */
@Component
public class OllamaClient {

    /** Ollama est arrêté, le modèle n'est pas téléchargé, ou la réponse est inutilisable. */
    public static class IaLocaleIndisponibleException extends RuntimeException {
        IaLocaleIndisponibleException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    private static final Logger log = LoggerFactory.getLogger(OllamaClient.class);
    private static final ObjectMapper JSON = new ObjectMapper();

    private final IaLocaleProperties props;
    private final HttpClient http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(3)).build();

    public OllamaClient(IaLocaleProperties props) {
        this.props = props;
    }

    /**
     * @param consigne règles générales, ou null
     * @param schema   schéma JSON imposé à la réponse, ou null pour du texte
     * @return le texte de la réponse
     */
    public String demander(String consigne, String question, List<byte[]> images, Map<String, Object> schema,
                           int longueurMax) {
        List<Map<String, Object>> messages = new ArrayList<>();
        if (consigne != null) {
            messages.add(Map.of("role", "system", "content", consigne));
        }
        messages.add(Map.of("role", "user", "content", question,
                "images", images.stream().map(Base64.getEncoder()::encodeToString).toList()));
        Map<String, Object> corps = new LinkedHashMap<>();
        corps.put("model", props.modele());
        corps.put("stream", false);
        corps.put("keep_alive", "30m");
        corps.put("options", Map.of("temperature", 0, "num_ctx", 4096, "num_predict", longueurMax));
        corps.put("messages", messages);
        if (schema != null) {
            corps.put("format", schema);
        }
        try {
            HttpResponse<String> reponse = http.send(HttpRequest.newBuilder(URI.create(props.url() + "/api/chat"))
                    .timeout(Duration.ofSeconds(props.delaiSecondes()))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(corps)))
                    .build(), HttpResponse.BodyHandlers.ofString());
            if (reponse.statusCode() != 200) {
                log.warn("IA locale : réponse {}", reponse.statusCode());   // ex. 404 : modèle pas téléchargé
                throw new IaLocaleIndisponibleException("IA locale en erreur (" + reponse.statusCode() + ")", null);
            }
            JsonNode json = JSON.readTree(reponse.body());
            if (!"stop".equals(json.path("done_reason").asText())) {
                throw new IaLocaleIndisponibleException("Réponse de l'IA incomplète", null);
            }
            return json.path("message").path("content").asText();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IaLocaleIndisponibleException("Appel à l'IA interrompu", e);
        } catch (IOException e) {
            log.warn("IA locale injoignable : {}", e.getClass().getSimpleName());
            throw new IaLocaleIndisponibleException("IA locale indisponible (Ollama est-il lancé ?)", e);
        }
    }
}
