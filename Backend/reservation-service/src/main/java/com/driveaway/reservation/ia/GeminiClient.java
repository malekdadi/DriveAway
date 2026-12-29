package com.driveaway.reservation.ia;

import com.driveaway.reservation.config.GeminiProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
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

/**
 * Appel de l'IA gratuite en ligne (Google Gemini, API Interactions), partagé par toutes les lectures de photos
 * et de textes. Rien à installer : il faut Internet et une clé gratuite (GEMINI_API_KEY).
 * <p>
 * Les photos et les textes partent chez Google, qui peut s'en servir pour améliorer ses produits avec l'offre
 * gratuite : pour la démonstration, n'envoyer que des spécimens.
 */
@Component
public class GeminiClient {

    /** Clé absente ou refusée, limite gratuite atteinte, pas d'Internet, ou réponse inutilisable. */
    public static class IaIndisponibleException extends RuntimeException {
        IaIndisponibleException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    private static final Logger log = LoggerFactory.getLogger(GeminiClient.class);
    private static final ObjectMapper JSON = new ObjectMapper();

    /** La réflexion du modèle compte dans la longueur maximale : cette marge évite une réponse coupée. */
    private static final int MARGE_REFLEXION = 1000;
    private static final long PAUSE_AVANT_NOUVEL_ESSAI_MS = 2000;

    private final GeminiProperties props;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    public GeminiClient(GeminiProperties props) {
        this.props = props;
    }

    /**
     * @param consigne règles générales, ou null
     * @param schema   schéma JSON imposé à la réponse, ou null pour du texte
     * @return le texte de la réponse
     */
    public String demander(String consigne, String question, List<byte[]> images, Map<String, Object> schema,
                           int longueurMax) {
        if (props.cle().isBlank()) {
            throw new IaIndisponibleException("IA non configurée : la clé GEMINI_API_KEY est absente", null);
        }
        try {
            String corps = JSON.writeValueAsString(corps(consigne, question, images, schema, longueurMax));
            HttpResponse<String> reponse = envoyer(corps);
            if (reponse.statusCode() == 503) {   // surcharge passagère
                Thread.sleep(PAUSE_AVANT_NOUVEL_ESSAI_MS);
                reponse = envoyer(corps);
            }
            if (reponse.statusCode() != 200) {
                log.warn("IA Gemini : réponse {}", reponse.statusCode());
                throw new IaIndisponibleException(messageErreur(reponse.statusCode()), null);
            }
            return texte(JSON.readTree(reponse.body()));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IaIndisponibleException("Appel à l'IA interrompu", e);
        } catch (IOException e) {
            log.warn("IA Gemini injoignable : {}", e.getClass().getSimpleName());
            throw new IaIndisponibleException("IA injoignable (vérifiez la connexion Internet)", e);
        }
    }

    private Map<String, Object> corps(String consigne, String question, List<byte[]> images,
                                      Map<String, Object> schema, int longueurMax) throws IOException {
        List<Map<String, Object>> entree = new ArrayList<>();
        entree.add(Map.of("type", "text", "text", question));
        for (byte[] image : images) {
            byte[] envoyee = estGif(image) ? enPng(image) : image;
            entree.add(Map.of("type", "image", "mime_type", format(envoyee),
                    "data", Base64.getEncoder().encodeToString(envoyee)));
        }
        Map<String, Object> corps = new LinkedHashMap<>();
        corps.put("model", props.modele());
        corps.put("store", false);   // Google ne garde pas l'échange pour une relecture ultérieure
        if (consigne != null) {
            corps.put("system_instruction", consigne);
        }
        corps.put("input", entree);
        corps.put("generation_config", Map.of("thinking_level", "minimal",
                "max_output_tokens", longueurMax + MARGE_REFLEXION));
        if (schema != null) {
            corps.put("response_format", Map.of("type", "text", "mime_type", "application/json", "schema", schema));
        }
        return corps;
    }

    private HttpResponse<String> envoyer(String corps) throws IOException, InterruptedException {
        return http.send(HttpRequest.newBuilder(URI.create(props.url() + "/v1beta/interactions"))
                .timeout(Duration.ofSeconds(props.delaiSecondes()))
                .header("Content-Type", "application/json")
                .header("x-goog-api-key", props.cle().trim())
                .POST(HttpRequest.BodyPublishers.ofString(corps))
                .build(), HttpResponse.BodyHandlers.ofString());
    }

    private static String texte(JsonNode json) {
        StringBuilder texte = new StringBuilder();
        for (JsonNode etape : json.path("steps")) {
            if ("model_output".equals(etape.path("type").asText())) {
                for (JsonNode morceau : etape.path("content")) {
                    if ("text".equals(morceau.path("type").asText())) {
                        texte.append(morceau.path("text").asText());
                    }
                }
            }
        }
        if (!"completed".equals(json.path("status").asText()) || texte.isEmpty()) {
            throw new IaIndisponibleException("Réponse de l'IA incomplète", null);
        }
        return texte.toString();
    }

    private static String messageErreur(int statut) {
        return switch (statut) {
            case 400, 401, 403 -> "Demande refusée par l'IA (" + statut + ") : vérifiez la clé GEMINI_API_KEY";
            case 429 -> "Limite gratuite de l'IA atteinte : attendez une minute, puis réessayez";
            default -> "IA en erreur (" + statut + ")";
        };
    }

    private static boolean estGif(byte[] i) {
        return i.length > 3 && i[0] == 'G' && i[1] == 'I' && i[2] == 'F';
    }

    /** Format lu dans les premiers octets, plus sûr que le type annoncé par le navigateur. */
    private static String format(byte[] i) {
        if (i.length > 3 && (i[0] & 0xFF) == 0x89 && i[1] == 'P') {
            return "image/png";
        }
        return i.length > 11 && i[0] == 'R' && i[1] == 'I' && i[8] == 'W' ? "image/webp" : "image/jpeg";
    }

    /** Gemini ne lit pas le GIF. */
    private static byte[] enPng(byte[] gif) throws IOException {
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(gif));
        if (image == null) {
            throw new IaIndisponibleException("Photo illisible", null);
        }
        ByteArrayOutputStream sortie = new ByteArrayOutputStream();
        ImageIO.write(image, "png", sortie);
        return sortie.toByteArray();
    }
}
