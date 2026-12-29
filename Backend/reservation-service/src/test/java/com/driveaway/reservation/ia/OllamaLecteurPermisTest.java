package com.driveaway.reservation.ia;

import com.driveaway.reservation.config.IaLocaleProperties;
import com.driveaway.reservation.config.IaProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Lecture par l'IA locale, avec un faux serveur Ollama. */
class OllamaLecteurPermisTest {

    static final IaProperties ACTIVE = new IaProperties(true, "x", 5000, false);

    private static PermisLu lire(int statut, String fin, String contenu, AtomicReference<String> recu) throws Exception {
        HttpServer serveur = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        serveur.createContext("/api/chat", e -> {
            recu.set(new String(e.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] corps = new ObjectMapper().writeValueAsBytes(
                    Map.of("done_reason", fin, "message", Map.of("content", contenu)));
            e.sendResponseHeaders(statut, corps.length);
            e.getResponseBody().write(corps);
            e.close();
        });
        serveur.start();
        try {
            return new OllamaLecteurPermis(ACTIVE, new OllamaClient(new IaLocaleProperties(
                    "http://127.0.0.1:" + serveur.getAddress().getPort(), "modele-test", 5)))
                    .lire(new byte[]{1, 2, 3}, "image/jpeg");
        } finally {
            serveur.stop(0);
        }
    }

    @Test
    void permisLu_datesConverties_etPhotoEnvoyee() throws Exception {
        AtomicReference<String> recu = new AtomicReference<>();
        PermisLu lu = lire(200, "stop", "{\"typeDocument\":\"PERMIS\",\"nom\":\"DÉMO\",\"prenom\":\"Client\","
                + "\"dateNaissance\":\"14/09/1990\",\"dateDelivrance\":\"10.03.2012\",\"dateExpiration\":\"2032-03-10\","
                + "\"numeroPermis\":\"12/345678\",\"categories\":[\"B\"]}", recu);
        assertThat(lu).isEqualTo(new PermisLu(true, "Client DÉMO", "1990-09-14", "2012-03-10", "2032-03-10",
                "12/345678", java.util.List.of("B"), ""));
        assertThat(recu.get()).contains("AQID", "modele-test", "\"format\"");
    }

    @Test
    void autreDocument_nonLisible() throws Exception {
        assertThat(lire(200, "stop", "{\"typeDocument\":\"AUTRE\"}", new AtomicReference<>()).lisible()).isFalse();
    }

    @Test
    void erreurReponseCoupeeOuServeurArrete_lectureImpossible() {
        AtomicReference<String> recu = new AtomicReference<>();
        assertThatThrownBy(() -> lire(404, "stop", "", recu)).isInstanceOf(LecturePermisImpossibleException.class);
        assertThatThrownBy(() -> lire(200, "length", "{", recu)).isInstanceOf(LecturePermisImpossibleException.class);
        assertThatThrownBy(() -> new OllamaLecteurPermis(ACTIVE,
                new OllamaClient(new IaLocaleProperties("http://127.0.0.1:9", "m", 2)))
                .lire(new byte[]{1}, "image/png")).isInstanceOf(LecturePermisImpossibleException.class);
    }

    @Test
    void dateImpossibleOuAbsente_vide() {
        assertThat(OllamaLecteurPermis.dateIso("31/02/2030")).isEmpty();
        assertThat(OllamaLecteurPermis.dateIso("")).isEmpty();
        assertThat(OllamaLecteurPermis.dateIso("4b. 05/01/2006")).isEqualTo("2006-01-05");
    }
}
