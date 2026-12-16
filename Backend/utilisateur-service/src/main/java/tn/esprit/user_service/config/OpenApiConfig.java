package tn.esprit.user_service.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.servers.Server;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI userServiceOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("DriveAway — Utilisateur & Profil Service API")
                        .description("Gestion des comptes utilisateurs, liaison Keycloak, vérification KYC du permis, éligibilité, captcha et assistant.")
                        .version("1.0.0")
                        .contact(new Contact().name("Wissal Hamraoui")))
                .servers(List.of(
                        new Server().url("/").description("Serveur courant (API Gateway ou Direct)")
                ));
    }
}
