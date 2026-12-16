package com.driveaway.gateway.config;

import org.springframework.cloud.loadbalancer.annotation.LoadBalancerClient;
import org.springframework.cloud.loadbalancer.annotation.LoadBalancerClients;
import org.springframework.context.annotation.Configuration;

/**
 * Registers the RandomLoadBalancer strategy specifically for VEHICULE-SERVICE
 * (both uppercase explicit routes and lowercase discovery-locator routes),
 * while all other microservices continue using the default RoundRobinLoadBalancer.
 */
@Configuration
@LoadBalancerClients(
        value = {
                @LoadBalancerClient(name = "VEHICULE-SERVICE", configuration = VehiculeLoadBalancerConfig.class),
                @LoadBalancerClient(name = "vehicule-service", configuration = VehiculeLoadBalancerConfig.class)
        },
        defaultConfiguration = DefaultRoundRobinLoadBalancerConfig.class
)
public class LoadBalancerConfig {
}
