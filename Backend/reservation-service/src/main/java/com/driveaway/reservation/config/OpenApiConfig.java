package com.driveaway.reservation.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

/** Documentation Swagger du microservice : http://localhost:8082/swagger-ui.html */
@Configuration
public class OpenApiConfig {

    private static final String JETON = "bearerAuth";
    private static final String ERREUR = "Erreur";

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
                                2. `POST /api/reservations/{id}/permis` : faire valider la photo du permis
                                3. `PATCH /api/reservations/{id}/confirmation` : la confirmer
                                4. `POST /api/reservations/contrats` : créer le contrat
                                5. `POST /api/reservations/contrats/{id}/signature/code` puis
                                   `POST /api/reservations/contrats/{id}/signature` : signature électronique (code OTP)
                                6. `PATCH /api/reservations/contrats/{id}/depart` puis `/retour`
                                7. `GET /api/reservations/contrats/{id}/pdf` : télécharger le PDF
                                """)
                        .contact(new Contact().name("Nouha Bel Hadj Maouia")))
                .servers(List.of(
                        // URL relative : "Try it out" vise le serveur qui affiche le Swagger (Gateway 8080 ou direct 8082)
                        new Server().url("/").description("Serveur courant (Gateway ou Direct)"),
                        new Server().url("http://localhost:" + port).description("Accès direct au service"),
                        new Server().url("http://100.78.116.80:8080").description("Via l'API Gateway (Tailscale)")))
                // Bouton « Authorize » : le jeton Keycloak est envoyé avec chaque requête
                .components(new Components()
                        .addSecuritySchemes(JETON, new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")
                                .description("Jeton JWT de Keycloak (rôle CLIENT ou ADMIN), vérifié par la Gateway")))
                .addSecurityItem(new SecurityRequirement().addList(JETON));
    }

    /**
     * Codes communs à toutes les routes : 400, 401 et 403. Les autres (201, 404, 409...) sont écrits
     * au-dessus de chaque méthode avec @ApiResponse.
     */
    @Bean
    public OpenApiCustomizer codesCommuns() {
        return api -> {
            // Ajouté ici : springdoc retire les modèles qu'aucune méthode ne renvoie
            api.getComponents().addSchemas(ERREUR, modeleErreur());
            api.getPaths().values().stream()
                    .flatMap(chemin -> chemin.readOperations().stream())
                    .forEach(OpenApiConfig::completer);
        };
    }

    private static Schema<?> modeleErreur() {
        return new ObjectSchema()
                .description("Format de toutes les erreurs du service")
                .addProperty("timestamp", new StringSchema().example("2027-01-10T10:15:30"))
                .addProperty("status", new IntegerSchema().description("Code HTTP"))
                .addProperty("error", new StringSchema().description("Nom du code HTTP"))
                .addProperty("message", new StringSchema().example("Explication à afficher à l'utilisateur"));
    }

    private static void completer(Operation operation) {
        ApiResponses codes = operation.getResponses();
        if (operation.getRequestBody() != null || operation.getParameters() != null) {
            codes.putIfAbsent("400", new ApiResponse().description("Données invalides"));
        }
        // Réponses de la Gateway, sans corps
        codes.addApiResponse("401", new ApiResponse().description("Jeton absent, invalide ou expiré"));
        codes.addApiResponse("403", new ApiResponse().description("Rôle insuffisant pour cette action"));
        codes.forEach((code, reponse) -> {
            if (code.compareTo("400") >= 0 && !code.equals("401") && !code.equals("403")) {
                reponse.setContent(new Content().addMediaType("application/json", new MediaType()
                        .schema(new Schema<>().$ref("#/components/schemas/" + ERREUR))));
            }
        });
    }
}
