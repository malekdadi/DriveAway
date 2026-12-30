package tn.driveaway.billing.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    public static final String BEARER_AUTH_SCHEME = "bearerAuth";

    @Bean
    public OpenAPI facturationOpenAPI() {
        return new OpenAPI()
            .info(new Info()
                .title("DriveAway — Microservice Facturation & Paiements")
                .description("API REST de gestion des factures, cautions, paiements espèces/Stripe Checkout (test) et génération PDF.")
                .version("1.0.0"))
            .servers(List.of(
                new Server().url("/").description("Serveur courant (API Gateway ou Direct)")
            ))
            .components(new Components()
                .addSecuritySchemes(BEARER_AUTH_SCHEME, new SecurityScheme()
                    .name(BEARER_AUTH_SCHEME)
                    .type(SecurityScheme.Type.HTTP)
                    .scheme("bearer")
                    .bearerFormat("JWT")
                    .description("Jeton JWT Keycloak (realm driveaway — rôles CLIENT ou ADMIN)")))
            .addSecurityItem(new SecurityRequirement().addList(BEARER_AUTH_SCHEME));
    }
}
