package com.driveaway.apigateway.config;

import org.springframework.cloud.client.ServiceInstance;
import org.springframework.cloud.loadbalancer.core.RandomLoadBalancer;
import org.springframework.cloud.loadbalancer.core.ReactorLoadBalancer;
import org.springframework.cloud.loadbalancer.core.ServiceInstanceListSupplier;
import org.springframework.cloud.loadbalancer.support.LoadBalancerClientFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;

/**
 * Configuration du Load Balancer RANDOM pour le service "maintenance-service".
 *
 * Cours Partie 5 — Question 3 de l'atelier :
 * "Configurer et tester l'algorithme Random en l'appliquant uniquement au service candidat."
 *
 * Cette classe est annotée @LoadBalancerClient dans MaintenanceServiceLoadBalancer
 * pour s'appliquer uniquement à maintenance-service.
 *
 * Algorithmes disponibles (cours Partie 5) :
 *  - Round Robin  : par défaut, distribue cycliquement (RoundRobinLoadBalancer)
 *  - Random       : instance aléatoire à chaque requête (RandomLoadBalancer)
 */
@org.springframework.context.annotation.Configuration
public class LoadBalancerConfig {

    @Bean
    public ReactorLoadBalancer<ServiceInstance> randomLoadBalancer(
            Environment environment,
            LoadBalancerClientFactory loadBalancerClientFactory) {

        String name = environment.getProperty(LoadBalancerClientFactory.PROPERTY_NAME);

        return new RandomLoadBalancer(
                loadBalancerClientFactory.getLazyProvider(name, ServiceInstanceListSupplier.class),
                name
        );
    }
}
