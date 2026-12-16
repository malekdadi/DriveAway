package com.driveaway.gateway.config;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.cloud.loadbalancer.core.RandomLoadBalancer;
import org.springframework.cloud.loadbalancer.core.ReactorServiceInstanceLoadBalancer;
import org.springframework.cloud.loadbalancer.core.ServiceInstanceListSupplier;
import org.springframework.cloud.loadbalancer.support.LoadBalancerClientFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.core.env.Environment;

/**
 * Custom non-default LoadBalancer configuration isolated to VEHICULE-SERVICE.
 * Intentionally omits @Configuration so Spring Boot does not apply it globally
 * to every microservice; instead it is loaded via @LoadBalancerClient.
 */
public class VehiculeLoadBalancerConfig {

    @Bean
    @Primary
    public ReactorServiceInstanceLoadBalancer vehiculeRandomLoadBalancer(
            Environment environment,
            LoadBalancerClientFactory loadBalancerClientFactory) {

        String serviceId = environment.getProperty(LoadBalancerClientFactory.PROPERTY_NAME);
        ObjectProvider<ServiceInstanceListSupplier> supplierProvider =
                loadBalancerClientFactory.getLazyProvider(serviceId, ServiceInstanceListSupplier.class);

        return new LoggingLoadBalancerDelegate(
                new RandomLoadBalancer(supplierProvider, serviceId),
                "RANDOM",
                serviceId
        );
    }
}
