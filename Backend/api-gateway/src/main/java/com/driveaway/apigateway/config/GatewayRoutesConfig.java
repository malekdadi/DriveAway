package com.driveaway.apigateway.config;

import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.cloud.gateway.route.builder.RouteLocatorBuilder;
import org.springframework.context.annotation.Configuration;

/**
 * Configuration Java des routes — Méthode 1 (cours Partie 4).
 * Routes déclarées dans application.properties (Méthode 2 active).
 * Pour basculer : ajouter @Bean sur la méthode et vider application.properties des routes.
 */
@Configuration
public class GatewayRoutesConfig {

    // @Bean  ← décommenter pour utiliser la méthode Java au lieu de application.properties
    public RouteLocator gatewayRoutes(RouteLocatorBuilder builder) {
        return builder.routes()
                .route("MAINTENANCE-SERVICE", r -> r
                        .path("/maintenances/**")
                        .uri("lb://maintenance-service"))
                .route("RESERVATION-SERVICE", r -> r
                        .path("/reservations/**")
                        .uri("lb://reservation-service"))
                .route("VEHICULE-SERVICE", r -> r
                        .path("/vehicules/**")
                        .uri("lb://vehicule-service"))
                .route("CLIENT-SERVICE", r -> r
                        .path("/clients/**")
                        .uri("lb://client-service"))
                .build();
    }
}
