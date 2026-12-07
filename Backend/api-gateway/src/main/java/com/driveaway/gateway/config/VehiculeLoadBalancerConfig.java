package com.driveaway.gateway.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.cloud.client.ServiceInstance;
import org.springframework.cloud.client.loadbalancer.Request;
import org.springframework.cloud.client.loadbalancer.Response;
import org.springframework.cloud.loadbalancer.core.RandomLoadBalancer;
import org.springframework.cloud.loadbalancer.core.ReactorServiceInstanceLoadBalancer;
import org.springframework.cloud.loadbalancer.core.ServiceInstanceListSupplier;
import org.springframework.cloud.loadbalancer.support.LoadBalancerClientFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;
import reactor.core.publisher.Mono;

/**
 * Custom non-default LoadBalancer configuration isolated to VEHICULE-SERVICE.
 * Intentionally omits @Configuration so Spring Boot does not apply it globally
 * to every microservice; instead it is loaded via @LoadBalancerClient.
 */
public class VehiculeLoadBalancerConfig {

    private static final Logger log = LoggerFactory.getLogger(VehiculeLoadBalancerConfig.class);

    @Bean
    public ReactorServiceInstanceLoadBalancer vehiculeRandomLoadBalancer(
            Environment environment,
            LoadBalancerClientFactory loadBalancerClientFactory) {

        String serviceId = environment.getProperty(LoadBalancerClientFactory.PROPERTY_NAME);
        ObjectProvider<ServiceInstanceListSupplier> supplierProvider =
                loadBalancerClientFactory.getLazyProvider(serviceId, ServiceInstanceListSupplier.class);

        RandomLoadBalancer delegate = new RandomLoadBalancer(supplierProvider, serviceId);

        return new ReactorServiceInstanceLoadBalancer() {
            @Override
            public Mono<Response<ServiceInstance>> choose(Request request) {
                return delegate.choose(request).doOnNext(response -> {
                    if (response.hasServer()) {
                        ServiceInstance instance = response.getServer();
                        log.info("⚖️ [LOAD-BALANCER: RANDOM] Service={} -> Selected={}:{} (InstanceId={})",
                                serviceId, instance.getHost(), instance.getPort(), instance.getInstanceId());
                    } else {
                        log.warn("⚖️ [LOAD-BALANCER: RANDOM] Service={} -> No available instances", serviceId);
                    }
                });
            }
        };
    }
}
