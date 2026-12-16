package com.driveaway.gateway.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

import java.time.Instant;
import java.util.Map;

/**
 * Fallback endpoints triggered by the Gateway Resilience4j Circuit Breaker
 * when a downstream microservice is unavailable or slow (Atelier 6 Bonus).
 */
@RestController
@RequestMapping("/fallback")
public class FallbackController {

    @RequestMapping("/vehicules")
    public Mono<ResponseEntity<Map<String, Object>>> vehiculesFallback() {
        return Mono.just(ResponseEntity.ok(Map.of(
                "service", "VEHICULE-SERVICE",
                "message", "Service Véhicules temporairement indisponible (Circuit Breaker actif)",
                "degraded", true,
                "timestamp", Instant.now().toString()
        )));
    }
}
