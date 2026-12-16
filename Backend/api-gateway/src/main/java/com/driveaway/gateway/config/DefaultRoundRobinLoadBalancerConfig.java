package com.driveaway.gateway.config;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.cloud.loadbalancer.core.ReactorServiceInstanceLoadBalancer;
import org.springframework.cloud.loadbalancer.core.RoundRobinLoadBalancer;
import org.springframework.cloud.loadbalancer.core.ServiceInstanceListSupplier;
import org.springframework.cloud.loadbalancer.support.LoadBalancerClientFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;

/**
 * Default logged Round-Robin LoadBalancer applied to all microservices
 * other than VEHICULE-SERVICE (intentionally omits @Configuration).
 */
public class DefaultRoundRobinLoadBalancerConfig {

    @Bean
    public ReactorServiceInstanceLoadBalancer defaultRoundRobinLoadBalancer(
            Environment environment,
            LoadBalancerClientFactory loadBalancerClientFactory) {

        String serviceId = environment.getProperty(LoadBalancerClientFactory.PROPERTY_NAME);
        ObjectProvider<ServiceInstanceListSupplier> supplierProvider =
                loadBalancerClientFactory.getLazyProvider(serviceId, ServiceInstanceListSupplier.class);

        return new LoggingLoadBalancerDelegate(
                new RoundRobinLoadBalancer(supplierProvider, serviceId),
                "ROUND-ROBIN",
                serviceId
        );
    }
}
