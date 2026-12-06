package com.driveaway.apigateway.filter;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * Filtre global de logging.
 *
 * Cours Partie 6 (Observabilité) :
 * "Chaque requête loguée avec un X-Correlation-Id propagé de bout en bout"
 *
 * Ce filtre :
 *  - Logue chaque requête entrante (méthode + chemin)
 *  - Logue le service cible après résolution Eureka
 *  - Propage un X-Correlation-Id pour le tracing distribué
 */
@Component
public class LoggingFilter implements GlobalFilter, Ordered {

    private static final Logger log = LoggerFactory.getLogger(LoggingFilter.class);

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpRequest request = exchange.getRequest();

        String correlationId = request.getHeaders().getFirst("X-Correlation-Id");
        if (correlationId == null) {
            correlationId = java.util.UUID.randomUUID().toString();
        }

        final String finalCorrelationId = correlationId;

        log.info("[GATEWAY] {} {} | X-Correlation-Id: {}",
                request.getMethod(),
                request.getURI().getPath(),
                finalCorrelationId);

        // Propager le X-Correlation-Id vers le microservice en aval
        ServerHttpRequest mutatedRequest = request.mutate()
                .header("X-Correlation-Id", finalCorrelationId)
                .build();

        return chain.filter(exchange.mutate().request(mutatedRequest).build())
                .then(Mono.fromRunnable(() ->
                        log.info("[GATEWAY] Reponse status: {} | X-Correlation-Id: {}",
                                exchange.getResponse().getStatusCode(),
                                finalCorrelationId)
                ));
    }

    @Override
    public int getOrder() {
        return -1; // S'exécute en premier
    }
}
