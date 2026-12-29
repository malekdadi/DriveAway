package com.driveaway.reservation.ia;

import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.driveaway.reservation.config.IaProperties;
import com.driveaway.reservation.model.GraviteDommage;
import com.driveaway.reservation.model.TypeDommage;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Requête Claude de l'état des lieux, vérifiée sans appel réel (faux serveur local). */
class ClaudeAnalyseurDommagesTest {

    static final List<PhotoAAnalyser> DEPART = List.of(
            new PhotoAAnalyser("avant-gauche.jpg", "image/jpeg", new byte[]{1, 2, 3}),
            new PhotoAAnalyser("arriere.png", "image/png", new byte[]{4, 5, 6}));
    static final List<PhotoAAnalyser> RETOUR = List.of(
            new PhotoAAnalyser("avant-gauche.jpg", "image/jpeg", new byte[]{7, 8, 9}));

    @Test
    void requete_libelleChaquePhotoAvantDeLEnvoyer() {
        String corps = ClaudeAnalyseurDommages.requete("claude-opus-5-5", DEPART, RETOUR).rawParams()._body().toString();
        assertThat(corps).contains("DÉPART 1 (avant-gauche.jpg)", "DÉPART 2 (arriere.png)",
                "RETOUR 1 (avant-gauche.jpg)", "AQID", "BAUG", "BwgJ", "nouveauxDommages");
        assertThat(corps.indexOf("DÉPART 2")).isLessThan(corps.indexOf("RETOUR 1"));
    }

    @Test
    void iaDesactivee_analyseImpossible() {
        var analyseur = new ClaudeAnalyseurDommages(new IaProperties(false, "claude-opus-5-5", 5000, false),
                new FournisseurClientClaude());
        assertThatThrownBy(() -> analyseur.comparer(DEPART, RETOUR)).isInstanceOf(AnalyseImpossibleException.class);
    }

    @Test
    void reponseDeLApi_convertieEnDommages() throws Exception {
        String analyse = """
                {"photosComparables":true,"nouveauxDommages":[{"type":"BOSSE","gravite":"MOYENNE",
                "emplacement":"portière avant gauche","description":"bosse de 5 cm","photoRetour":1}],"remarque":""}""";
        String reponse = new ObjectMapper().writeValueAsString(Map.of(
                "id", "msg_test", "type", "message", "role", "assistant", "model", "claude-opus-5-5",
                "content", List.of(Map.of("type", "text", "text", analyse)),
                "stop_reason", "end_turn",
                "usage", Map.of("input_tokens", 10, "output_tokens", 10)));
        AtomicReference<String> requeteRecue = new AtomicReference<>();
        HttpServer serveur = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        serveur.createContext("/", echange -> {
            requeteRecue.set(new String(echange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] corps = reponse.getBytes(StandardCharsets.UTF_8);
            echange.getResponseHeaders().add("Content-Type", "application/json");
            echange.sendResponseHeaders(200, corps.length);
            echange.getResponseBody().write(corps);
            echange.close();
        });
        serveur.start();
        var client = AnthropicOkHttpClient.builder().apiKey("cle-de-test")
                .baseUrl("http://127.0.0.1:" + serveur.getAddress().getPort()).maxRetries(0).build();
        try {
            AnalyseDommages a = new ClaudeAnalyseurDommages(new IaProperties(true, "claude-opus-5-5", 5000, false),
                    new FournisseurClientClaude(client)).comparer(DEPART, RETOUR);
            assertThat(a.photosComparables()).isTrue();
            assertThat(a.nouveauxDommages()).singleElement().satisfies(d -> {
                assertThat(d.type()).isEqualTo(TypeDommage.BOSSE);
                assertThat(d.gravite()).isEqualTo(GraviteDommage.MOYENNE);
                assertThat(d.photoRetour()).isEqualTo(1);
            });
            assertThat(requeteRecue.get()).contains("\"fallbacks\":\"default\"", "\"effort\":\"medium\"",
                    "\"output_config\"", "RAYURE", "GRAVE");
        } finally {
            client.close();
            serveur.stop(0);
        }
    }
}
