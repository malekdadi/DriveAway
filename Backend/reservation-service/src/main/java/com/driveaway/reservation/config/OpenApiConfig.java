package com.driveaway.reservation.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.servers.Server;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

/** Documentation Swagger du microservice : http://localhost:8082/swagger-ui.html */
@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI reservationOpenApi(@Value("${server.port:8082}") int port) {
        return new OpenAPI()
                .info(new Info()
                        .title("DriveAway - Reservation Service API")
                        .version("1.0.0")
                        .description("""
                                Gestion des réservations et des contrats de location.

                                **Scénario de test conseillé :**
                                1. `POST /api/reservations` : créer une réservation (statut EN_ATTENTE)
                                2. `PATCH /api/reservations/{id}/confirmation` : la confirmer
                                3. `POST /api/reservations/contrats` : créer le contrat
                                4. `POST /api/reservations/contrats/{id}/signature/code` puis
                                   `POST /api/reservations/contrats/{id}/signature` : signature électronique (code OTP)
                                5. `PATCH /api/reservations/contrats/{id}/depart` puis `/retour`
                                6. `GET /api/reservations/contrats/{id}/pdf` : télécharger le PDF
                                """)
                        .contact(new Contact().name("Nouha Bel Hadj Maouia")))
                .servers(List.of(
                        // URL relative : "Try it out" vise le serveur qui affiche le Swagger (Gateway 8080 ou direct 8082)
                        new Server().url("/").description("Serveur courant (Gateway ou Direct)"),
                        new Server().url("http://localhost:" + port).description("Accès direct au service"),
                        new Server().url("http://100.78.116.80:8080").description("Via l'API Gateway (Tailscale)")));
    }
}
