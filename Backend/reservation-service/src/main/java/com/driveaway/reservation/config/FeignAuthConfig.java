package com.driveaway.reservation.config;

import feign.RequestInterceptor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Propagation du JWT Keycloak vers les autres microservices (vehicule-service, etc.).
 * <p>
 * Le header {@code Authorization} de la requête HTTP entrante est recopié sur chaque appel Feign.
 * Sans requête entrante (tâche planifiée, test unitaire) ou sans header, rien n'est ajouté.
 * <p>
 * Le circuit breaker Resilience4j exécute l'appel dans un autre thread, mais Spring Cloud OpenFeign
 * y recopie lui-même le {@link RequestContextHolder} : le token est donc bien visible ici
 * (vérifié par {@code FeignAuthPropagationIntegrationTest}).
 */
@Configuration
public class FeignAuthConfig {

    @Bean
    public RequestInterceptor authorizationPropagationInterceptor() {
        return template -> {
            RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
            if (attributes instanceof ServletRequestAttributes servletAttributes) {
                String authHeader = servletAttributes.getRequest().getHeader(HttpHeaders.AUTHORIZATION);
                if (authHeader != null && !authHeader.isBlank()) {
                    template.header(HttpHeaders.AUTHORIZATION, authHeader);
                }
            }
        };
    }
}
