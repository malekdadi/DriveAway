package com.driveaway.agence.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

@Configuration
public class OpenApiConfig {

    public static final String BEARER_AUTH_SCHEME = "bearerAuth";

    @Bean
    public OpenAPI agenceServiceOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("DriveAway — Agence & Lieux de Retrait API")
                        .description("Contrat OpenAPI du microservice agence-service : gestion des agences, horaires d'ouverture, points de retrait/retour, proximité GPS, statistiques du réseau, intégration OpenFeign/Eureka, sécurité Keycloak JWT (ADMIN/CLIENT) et notifications RabbitMQ.")
                        .version("1.0.0")
                        .contact(new Contact()
                                .name("Mahmoud Arfaoui")
                                .email("mahmoud.arfaoui@esprit.tn")))
                .servers(List.of(
                        new Server().url("/").description("Serveur courant (API Gateway ou Direct)")
                ))
                .components(new Components()
                        .addSecuritySchemes(BEARER_AUTH_SCHEME, new SecurityScheme()
                                .name(BEARER_AUTH_SCHEME)
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")
                                .description("Jeton JWT Keycloak (realm driveaway — rôles ADMIN pour écritures, GET catalogue public)")))
                .addSecurityItem(new SecurityRequirement().addList(BEARER_AUTH_SCHEME));
    }
}
