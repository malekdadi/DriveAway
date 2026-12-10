package com.driveaway.agence.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI agenceServiceOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("DriveAway — Agence & Lieux de Retrait API")
                        .description("Contrat OpenAPI du microservice agence-service : gestion des agences, horaires d'ouverture, points de retrait/retour, proximité GPS, statistiques du réseau, intégration OpenFeign/Eureka et notifications RabbitMQ.")
                        .version("1.0.0")
                        .contact(new Contact()
                                .name("Mahmoud Arfaoui")
                                .email("mahmoud.arfaoui@esprit.tn")));
    }
}
