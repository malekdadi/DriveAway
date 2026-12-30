package com.driveaway.maintenance_service.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import io.swagger.v3.oas.models.tags.Tag;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

@Configuration
public class OpenApiConfig {

    private static final String BEARER_AUTH_SCHEME = "bearerAuth";

    @Bean
    public OpenAPI maintenanceOpenAPI() {
        return new OpenAPI()
                                .info(new Info()
                                                .title("🔧 Maintenance Service — API Documentation")
                                                .version("1.0.0")
                                                .description("""
                                                                ## Microservice : **maintenance-service** (port 8086)

                                                                Projet **DriveAway** — Gestion de flotte automobile.

                                                                ---

                                                                ### 🏗️ Architecture microservices
                                                                | Composant | Rôle | Port |
                                                                |---|---|---|
                                                                | **Eureka Server** | Service Discovery | 8761 |
                                                                | **API Gateway** | Point d'entrée unique | 8080 |
                                                                | **maintenance-service** | Ce service | 8086 |
                                                                | **notification-service** | Consumer RabbitMQ | 8088 |
                                                                | **vehicule-service** | Gestion des véhicules | 8087 |
                                                                | **reservation-service** | Gestion des réservations | 8082 |

                                                                ---

                                                                ### 🔗 Communication synchrone (OpenFeign + Circuit Breaker)
                                                                - **VehiculeClient** → `vehicule-service` via Eureka
                                                                - **ReservationClient** → `reservation-service` (fallback Resilience4j)

                                                                ---

                                                                ### 📨 Communication asynchrone (RabbitMQ)
                                                                | Queue | Direction | Déclencheur |
                                                                |---|---|---|
                                                                | `vehicule.immobilise` | maintenance → notification-service | POST /interventions |
                                                                | `location.terminee` | reservation → maintenance | Retour de location |
                                                                | `notification.user` | maintenance → notification-service | Levée d'immobilisation |

                                                                ---

                                                                ### 📋 Règles métier clés
                                                                - Véhicule déjà immobilisé → **409 Conflict**
                                                                - Intervention PLANIFIEE/EN_COURS → immobilisation automatique
                                                                - Intervention TERMINEE/ANNULEE → levée automatique + notification
                                                                - TCO ≥ 3000 DT → alerte réforme
                                                                - Kilométrage % 10000 < 500 → vidange automatique

                                                                ---

                                                                ### ✅ Codes HTTP
                                                                | Code | Signification |
                                                                |---|---|
                                                                | 200 | OK |
                                                                | 201 | Created |
                                                                | 204 | No Content |
                                                                | 400 | Bad Request |
                                                                | 404 | Not Found |
                                                                | 409 | Conflict |
                                                                | 500 | Internal Server Error |
                                                                """)
                                                .contact(new Contact().name("Farah").email("farah@driveaway.com")))
                                .servers(List.of(
                                                new Server().url("/").description(
                                                                "Serveur courant (Direct ou API Gateway)")))
                                .components(new Components()
                                                .addSecuritySchemes(BEARER_AUTH_SCHEME, new SecurityScheme()
                                                                .name(BEARER_AUTH_SCHEME)
                                                                .type(SecurityScheme.Type.HTTP)
                                                                .scheme("bearer")
                                                                .bearerFormat("JWT")
                                                                .description("Jeton JWT Keycloak (ADMIN pour backoffice/interventions, CLIENT pour /api/maintenance/client-requests)")))
                                .addSecurityItem(new SecurityRequirement().addList(BEARER_AUTH_SCHEME))
                                .tags(List.of(
                                                new Tag().name("Maintenance & Interventions").description(
                                                                "CRUD interventions + recherche + pagination"),
                                                new Tag().name("Immobilisations")
                                                                .description("Gestion des immobilisations + RabbitMQ"),
                                                new Tag().name("Métriques & Dashboard")
                                                                .description("Dashboard, TCO, seuil de réforme"),
                                                new Tag().name("Métiers Avancés").description(
                                                                "Détection automatique, garages proches")));
        }
}
