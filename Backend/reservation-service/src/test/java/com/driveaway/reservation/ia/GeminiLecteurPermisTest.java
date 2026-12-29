package com.driveaway.reservation.ia;

import com.driveaway.reservation.config.GeminiProperties;
import com.driveaway.reservation.config.IaProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Lecture par l'IA Gemini, avec un faux serveur. */
class GeminiLecteurPermisTest {

    static final IaProperties ACTIVE = new IaProperties(true, "x", 5000, false);

    private static PermisLu lire(int statut, String fin, String contenu, AtomicReference<String> recu) throws Exception {
        HttpServer serveur = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        serveur.createContext("/v1beta/interactions", e -> {
            recu.set(e.getRequestHeaders().getFirst("x-goog-api-key") + " "
                    + new String(e.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] corps = new ObjectMapper().writeValueAsBytes(
                    Map.of("status", fin, "steps", List.of(Map.of("type", "thought"),
                            Map.of("type", "model_output", "content",
                                    List.of(Map.of("type", "text", "text", contenu))))));
            e.sendResponseHeaders(statut, corps.length);
            e.getResponseBody().write(corps);
            e.close();
        });
        serveur.start();
        try {
            return new GeminiLecteurPermis(ACTIVE, new GeminiClient(new GeminiProperties(
                    "http://127.0.0.1:" + serveur.getAddress().getPort(), "cle-test", "modele-test", 5)))
                    .lire(new byte[]{1, 2, 3}, "image/jpeg");
        } finally {
            serveur.stop(0);
        }
    }

    @Test
    void permisLu_datesConverties_etPhotoEnvoyee() throws Exception {
        AtomicReference<String> recu = new AtomicReference<>();
        PermisLu lu = lire(200, "completed", "{\"typeDocument\":\"PERMIS\",\"nom\":\"DÉMO\",\"prenom\":\"Client\","
                + "\"dateNaissance\":\"14/09/1990\",\"dateDelivrance\":\"10.03.2012\",\"dateExpiration\":\"2032-03-10\","
                + "\"numeroPermis\":\"12/345678\",\"categories\":[\"B\"]}", recu);
        assertThat(lu).isEqualTo(new PermisLu(true, "Client DÉMO", "1990-09-14", "2012-03-10", "2032-03-10",
                "12/345678", List.of("B"), ""));
        assertThat(recu.get()).contains("cle-test ", "AQID", "modele-test",
                "\"response_format\"", "\"store\":false");
    }

    @Test
    void autreDocument_nonLisible() throws Exception {
        assertThat(lire(200, "completed", "{\"typeDocument\":\"AUTRE\"}", new AtomicReference<>()).lisible()).isFalse();
    }

    @Test
    void erreurReponseCoupeeOuServeurArrete_lectureImpossible() {
        AtomicReference<String> recu = new AtomicReference<>();
        assertThatThrownBy(() -> lire(404, "completed", "", recu)).isInstanceOf(LecturePermisImpossibleException.class);
        assertThatThrownBy(() -> lire(200, "incomplete", "{", recu)).isInstanceOf(LecturePermisImpossibleException.class);
        assertThatThrownBy(() -> new GeminiLecteurPermis(ACTIVE,
                new GeminiClient(new GeminiProperties("http://127.0.0.1:9", "cle", "m", 2)))
                .lire(new byte[]{1}, "image/png")).isInstanceOf(LecturePermisImpossibleException.class);
    }

    @Test
    void cleAbsente_messageClair_sansAppel() {
        assertThatThrownBy(() -> new GeminiLecteurPermis(ACTIVE,
                new GeminiClient(new GeminiProperties("http://127.0.0.1:9", "", "m", 2)))
                .lire(new byte[]{1}, "image/png")).isInstanceOf(LecturePermisImpossibleException.class)
                .hasMessageContaining("GEMINI_API_KEY");
    }

    @Test
    void surcharge_unDeuxiemeEssai() throws Exception {
        AtomicInteger appels = new AtomicInteger();
        HttpServer serveur = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        serveur.createContext("/v1beta/interactions", e -> {
            byte[] corps = ("{\"status\":\"completed\",\"steps\":[{\"type\":\"model_output\","
                    + "\"content\":[{\"type\":\"text\",\"text\":\"door\"}]}]}").getBytes(StandardCharsets.UTF_8);
            e.sendResponseHeaders(appels.incrementAndGet() == 1 ? 503 : 200, corps.length);
            e.getResponseBody().write(corps);
            e.close();
        });
        serveur.start();
        try {
            GeminiClient ia = new GeminiClient(new GeminiProperties(
                    "http://127.0.0.1:" + serveur.getAddress().getPort(), "cle", "m", 5));
            assertThat(ia.demander(null, "?", List.of(), null, 20)).isEqualTo("door");
            assertThat(appels).hasValue(2);
        } finally {
            serveur.stop(0);
        }
    }

    @Test
    void dateImpossibleOuAbsente_vide() {
        assertThat(GeminiLecteurPermis.dateIso("31/02/2030")).isEmpty();
        assertThat(GeminiLecteurPermis.dateIso("")).isEmpty();
        assertThat(GeminiLecteurPermis.dateIso("4b. 05/01/2006")).isEqualTo("2006-01-05");
    }
}
