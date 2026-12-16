package com.driveaway.reservation;

import com.driveaway.reservation.client.VehiculeClient;
import com.driveaway.reservation.client.VehiculeDto;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Vérifie, avec le vrai client Feign + circuit breaker Resilience4j, que le JWT de la requête entrante
 * arrive bien jusqu'à vehicule-service (simulé par un petit serveur HTTP local).
 */
@SpringBootTest
@ActiveProfiles("test")
class FeignAuthPropagationIntegrationTest {

    private static final HttpServer FAUX_VEHICULE_SERVICE;
    /** Header Authorization reçu par le faux vehicule-service, à chaque appel ("" si absent). */
    private static final List<String> HEADERS_RECUS = new CopyOnWriteArrayList<>();

    static {
        try {
            FAUX_VEHICULE_SERVICE = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        FAUX_VEHICULE_SERVICE.createContext("/api/vehicules", exchange -> {
            String auth = exchange.getRequestHeaders().getFirst("Authorization");
            HEADERS_RECUS.add(auth == null ? "" : auth);
            byte[] body = """
                    {"idVehicule":1,"immatriculation":"123TU4567","marque":"Kia","modele":"Picanto",
                     "kilometrage":1000,"statut":"DISPONIBLE"}""".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        FAUX_VEHICULE_SERVICE.start();
    }

    @DynamicPropertySource
    static void vehiculeServiceLocal(DynamicPropertyRegistry registry) {
        registry.add("spring.cloud.discovery.client.simple.instances.vehicule-service[0].uri",
                () -> "http://localhost:" + FAUX_VEHICULE_SERVICE.getAddress().getPort());
    }

    @AfterAll
    static void arreterServeur() {
        FAUX_VEHICULE_SERVICE.stop(0);
    }

    @Autowired
    VehiculeClient vehiculeClient;
    @MockBean
    RabbitTemplate rabbitTemplate;

    @BeforeEach
    void reset() {
        HEADERS_RECUS.clear();
    }

    @AfterEach
    void nettoyerContexte() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void leTokenDeLaRequeteEntranteEstTransmisAVehiculeService() {
        MockHttpServletRequest requeteEntrante = new MockHttpServletRequest();
        requeteEntrante.addHeader("Authorization", "Bearer jwt-de-test");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(requeteEntrante));

        VehiculeDto vehicule = vehiculeClient.getVehicule(1L);
        vehiculeClient.changerStatut(1L, VehiculeClient.STATUT_LOUE);

        assertThat(vehicule).isNotNull();
        assertThat(vehicule.marque()).isEqualTo("Kia"); // vraie réponse, pas le fallback
        assertThat(HEADERS_RECUS).containsExactly("Bearer jwt-de-test", "Bearer jwt-de-test");
    }

    @Test
    void sansRequeteEntranteAucunHeaderNEstAjoute() {
        VehiculeDto vehicule = vehiculeClient.getVehicule(1L);

        assertThat(vehicule.marque()).isEqualTo("Kia");
        assertThat(HEADERS_RECUS).containsExactly("");
    }
}
