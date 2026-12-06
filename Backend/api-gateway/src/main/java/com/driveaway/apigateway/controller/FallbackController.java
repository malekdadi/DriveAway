package com.driveaway.apigateway.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

import java.util.Map;

/**
 * Contrôleur de fallback.
 *
 * Cours Partie 6 (Résilience — Circuit Breaker) :
 * "Éviter de solliciter un service déjà en panne"
 *
 * Ces endpoints sont appelés par le circuit breaker
 * quand un microservice en aval ne répond plus.
 */
@RestController
@RequestMapping("/fallback")
public class FallbackController {

    @GetMapping("/maintenance")
    public Mono<ResponseEntity<Map<String, Object>>> maintenanceFallback() {
        return Mono.just(ResponseEntity.ok(Map.of(
                "message", "Le service Maintenance est temporairement indisponible. Veuillez reessayer.",
                "service", "maintenance-service",
                "degraded", true
        )));
    }

    @GetMapping("/reservation")
    public Mono<ResponseEntity<Map<String, Object>>> reservationFallback() {
        return Mono.just(ResponseEntity.ok(Map.of(
                "message", "Le service Reservation est temporairement indisponible. Veuillez reessayer.",
                "service", "reservation-service",
                "degraded", true
        )));
    }

    @GetMapping("/vehicule")
    public Mono<ResponseEntity<Map<String, Object>>> vehiculeFallback() {
        return Mono.just(ResponseEntity.ok(Map.of(
                "message", "Le service Vehicule est temporairement indisponible. Veuillez reessayer.",
                "service", "vehicule-service",
                "degraded", true
        )));
    }

    @GetMapping("/client")
    public Mono<ResponseEntity<Map<String, Object>>> clientFallback() {
        return Mono.just(ResponseEntity.ok(Map.of(
                "message", "Le service Client est temporairement indisponible. Veuillez reessayer.",
                "service", "client-service",
                "degraded", true
        )));
    }
}
