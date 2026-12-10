package com.driveway.notification_user.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.servers.Server;
import io.swagger.v3.oas.models.tags.Tag;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI notificationOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("🔔 Notification User — API Documentation")
                        .version("1.0.0")
                        .description("""
                                ## Microservice : **notification-user** (port 8088)
                                
                                Ce service est un **Consumer RabbitMQ pur**.
                                Il n'expose pas d'endpoints métier : il écoute deux queues
                                et affiche les messages reçus dans sa console.
                                
                                ---
                                
                                ### 📨 Queues écoutées
                                | Queue | Émetteur | Contenu affiché |
                                |---|---|---|
                                | `vehicule.immobilise` | maintenance-service | ALERTE IMMOBILISATION MAINTENANCE |
                                | `notification.user` | maintenance-service | NOTIFICATION UTILISATEUR |
                                
                                ---
                                
                                ### ⚡ Test de durabilité (messages persistants)
                                1. **Arrêtez** ce service
                                2. Créez une intervention dans maintenance-service
                                3. Vérifiez `http://localhost:15672` → Queue `vehicule.immobilise` → **Ready = 1**
                                4. **Redémarrez** ce service → message consommé automatiquement
                                """)
                        .contact(new Contact().name("Farah").email("farah@driveaway.com")))
                .servers(List.of(
                        new Server().url("http://localhost:8088")
                                .description("Direct — notification-user")))
                .tags(List.of(
                        new Tag().name("Notification — Statut & Architecture")
                                .description("Statut du service et schéma de communication RabbitMQ")));
    }
}
