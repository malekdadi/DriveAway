package com.driveaway.reservation.ia;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Faux serveur de l'API Claude pour les tests : renvoie des réponses scriptées, dans l'ordre,
 * et garde le corps des requêtes reçues.
 */
public class FauxClaude implements AutoCloseable {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final HttpServer serveur;
    private final Deque<Object[]> reponses = new ConcurrentLinkedDeque<>();   // {statut HTTP, corps}
    public final List<String> requetes = new CopyOnWriteArrayList<>();
    public final AnthropicClient client;

    public FauxClaude() throws IOException {
        serveur = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        serveur.createContext("/", echange -> {
            requetes.add(new String(echange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            Object[] r = reponses.poll();
            if (r == null) {
                r = new Object[]{500, "{\"type\":\"error\",\"error\":{\"type\":\"api_error\",\"message\":\"plus de réponse\"}}"};
            }
            byte[] corps = ((String) r[1]).getBytes(StandardCharsets.UTF_8);
            echange.getResponseHeaders().add("Content-Type", "application/json");
            echange.sendResponseHeaders((int) r[0], corps.length);
            echange.getResponseBody().write(corps);
            echange.close();
        });
        serveur.start();
        client = AnthropicOkHttpClient.builder().apiKey("cle-de-test")
                .baseUrl("http://127.0.0.1:" + serveur.getAddress().getPort()).maxRetries(0).build();
    }

    /** Claude répond par du texte (fin du tour). */
    public FauxClaude texte(String texte) {
        return message(List.of(Map.of("type", "text", "text", texte)), "end_turn");
    }

    /** Claude demande un outil. */
    public FauxClaude outil(String id, String nom, Map<String, Object> entree) {
        return message(List.of(Map.of("type", "tool_use", "id", id, "name", nom, "input", entree)), "tool_use");
    }

    public FauxClaude erreur(int statut) {
        reponses.add(new Object[]{statut,
                "{\"type\":\"error\",\"error\":{\"type\":\"invalid_request_error\",\"message\":\"erreur de test\"}}"});
        return this;
    }

    private FauxClaude message(List<Map<String, Object>> contenu, String fin) {
        try {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", "msg_" + UUID.randomUUID());
            m.put("type", "message");
            m.put("role", "assistant");
            m.put("model", "claude-opus-5-5");
            m.put("content", contenu);
            m.put("stop_reason", fin);
            m.put("stop_sequence", null);
            m.put("usage", Map.of("input_tokens", 10, "output_tokens", 10));
            reponses.add(new Object[]{200, JSON.writeValueAsString(m)});
            return this;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public void close() {
        client.close();
        serveur.stop(0);
    }
}
