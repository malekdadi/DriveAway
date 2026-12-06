package com.driveaway.apigateway.config;

import org.springframework.cloud.loadbalancer.annotation.LoadBalancerClient;
import org.springframework.context.annotation.Configuration;

/**
 * Applique l'algorithme Random UNIQUEMENT au service "maintenance-service".
 *
 * Cours Partie 5 — Atelier Question 3 :
 * "Configurer et tester l'algorithme Random en l'appliquant uniquement au service candidat."
 *
 * Les autres services (reservation-service, vehicule-service, client-service)
 * continueront d'utiliser l'algorithme par défaut : Round Robin.
 */
@Configuration
@LoadBalancerClient(name = "maintenance-service", configuration = LoadBalancerConfig.class)
public class MaintenanceServiceLoadBalancer {
    // Cette classe est intentionnellement vide.
    // L'annotation @LoadBalancerClient suffit à lier la configuration.
}
