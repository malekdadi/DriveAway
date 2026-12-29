package com.driveaway.reservation.ia;

import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.models.beta.messages.StructuredMessageCreateParams;
import com.driveaway.reservation.config.IaProperties;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Requête Claude construite localement (aucun appel réseau). */
class ClaudeLecteurPermisTest {

    @Test
    void requete_contientPhotoSchemaEtModeleDeSecours() {
        StructuredMessageCreateParams<PermisLu> params =
                ClaudeLecteurPermis.requete("claude-opus-5-5", new byte[]{1, 2, 3}, "image/png");
        String corps = params.rawParams()._body().toString();
        assertThat(corps).contains("claude-opus-5-5", "image/png", "AQID", "dateExpiration", "nomComplet");
        assertThat(params.rawParams()._headers().values("anthropic-beta").toString())
                .contains("server-side-fallback-2026-07-01");
    }

    @Test
    void iaDesactivee_lectureImpossible() {
        ClaudeLecteurPermis lecteur = new ClaudeLecteurPermis(new IaProperties(false, "claude-opus-5-5", 5000, false), new FournisseurClientClaude());
        assertThatThrownBy(() -> lecteur.lire(new byte[]{1}, "image/png"))
                .isInstanceOf(LecturePermisImpossibleException.class);
    }

    @Test
    void apiInjoignable_lectureImpossible_pasDErreur500() {
        // Requête complète sérialisée puis envoyée vers une adresse fermée : vérifie aussi que le SDK
        // fonctionne avec la version de Jackson de Spring Boot
        var client = AnthropicOkHttpClient.builder().apiKey("cle-de-test").baseUrl("http://127.0.0.1:9")
                .maxRetries(0).build();
        ClaudeLecteurPermis lecteur = new ClaudeLecteurPermis(
                new IaProperties(true, "claude-opus-5-5", 5000, false), new FournisseurClientClaude(client));
        assertThatThrownBy(() -> lecteur.lire(new byte[]{1, 2, 3}, "image/jpeg"))
                .isInstanceOf(LecturePermisImpossibleException.class)
                .hasMessageContaining("indisponible");
        client.close();
    }

    @Test
    void reponseDeLApi_convertieEnPermisLu() throws Exception {
        String permis = "{\\\"lisible\\\":true,\\\"nomComplet\\\":\\\"Sami Ben Salah\\\","
                + "\\\"dateNaissance\\\":\\\"1995-06-01\\\",\\\"dateDelivrance\\\":\\\"2015-01-10\\\","
                + "\\\"dateExpiration\\\":\\\"2030-01-10\\\",\\\"numeroPermis\\\":\\\"12/345678\\\","
                + "\\\"categories\\\":[\\\"B\\\"],\\\"remarque\\\":\\\"\\\"}";
        String reponse = "{\"id\":\"msg_test\",\"type\":\"message\",\"role\":\"assistant\","
                + "\"model\":\"claude-opus-5-5\",\"content\":[{\"type\":\"text\",\"text\":\"" + permis + "\"}],"
                + "\"stop_reason\":\"end_turn\",\"stop_sequence\":null,"
                + "\"usage\":{\"input_tokens\":10,\"output_tokens\":10}}";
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
            PermisLu lu = new ClaudeLecteurPermis(new IaProperties(true, "claude-opus-5-5", 5000, false), new FournisseurClientClaude(client))
                    .lire(new byte[]{1, 2, 3}, "image/jpeg");
            assertThat(lu.lisible()).isTrue();
            assertThat(lu.nomComplet()).isEqualTo("Sami Ben Salah");
            assertThat(lu.dateExpiration()).isEqualTo("2030-01-10");
            assertThat(lu.categories()).containsExactly("B");
            assertThat(requeteRecue.get()).contains("\"fallbacks\":\"default\"", "\"output_config\"",
                    "\"effort\":\"low\"", "image/jpeg");
        } finally {
            client.close();
            serveur.stop(0);
        }
    }

    @Test
    void formatNonPrisEnCharge_refuse() {
        assertThatThrownBy(() -> ClaudeLecteurPermis.typeImage("application/pdf"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
