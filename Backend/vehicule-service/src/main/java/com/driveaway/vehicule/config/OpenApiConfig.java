package com.driveaway.vehicule.config;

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
    public OpenAPI vehiculeServiceOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("DriveAway - Vehicule Service API")
                        .description("Microservice de gestion des véhicules et catégories pour la plateforme DriveAway (GET catalogue public, opérations CRUD et Backoffice sécurisées ADMIN via Keycloak JWT).")
                        .version("1.0.0")
                        .contact(new Contact()
                                .name("Achref Reguiai")
                                .email("achref.reguiai@esprit.tn")))
                .servers(List.of(
                        new Server().url("/").description("Serveur courant (API Gateway ou Direct)")
                ))
                .components(new Components()
                        .addSecuritySchemes(BEARER_AUTH_SCHEME, new SecurityScheme()
                                .name(BEARER_AUTH_SCHEME)
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")
                                .description("Jeton JWT Keycloak (realm driveaway — rôle ADMIN requis pour écritures et Backoffice)")))
                .addSecurityItem(new SecurityRequirement().addList(BEARER_AUTH_SCHEME));
    }
}
