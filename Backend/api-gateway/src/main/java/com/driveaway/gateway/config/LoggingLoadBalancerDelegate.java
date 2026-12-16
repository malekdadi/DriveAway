package com.driveaway.gateway.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.client.ServiceInstance;
import org.springframework.cloud.client.loadbalancer.Request;
import org.springframework.cloud.client.loadbalancer.Response;
import org.springframework.cloud.loadbalancer.core.ReactorServiceInstanceLoadBalancer;
import reactor.core.publisher.Mono;

/**
 * Wraps a Spring Cloud LoadBalancer delegate so every chosen downstream host:port
 * is logged consistently across all microservices.
 */
public final class LoggingLoadBalancerDelegate implements ReactorServiceInstanceLoadBalancer {

    private static final Logger log = LoggerFactory.getLogger(LoggingLoadBalancerDelegate.class);

    private final ReactorServiceInstanceLoadBalancer delegate;
    private final String strategy;
    private final String serviceId;

    LoggingLoadBalancerDelegate(ReactorServiceInstanceLoadBalancer delegate, String strategy, String serviceId) {
        this.delegate = delegate;
        this.strategy = strategy;
        this.serviceId = serviceId;
    }

    @Override
    public Mono<Response<ServiceInstance>> choose(Request request) {
        return delegate.choose(request).doOnNext(response -> {
            if (response.hasServer()) {
                ServiceInstance instance = response.getServer();
                log.info("⚖️ [LOAD-BALANCER: {}] Service={} -> Selected={}:{} (InstanceId={})",
                        strategy, serviceId, instance.getHost(), instance.getPort(), instance.getInstanceId());
            } else {
                log.warn("⚖️ [LOAD-BALANCER: {}] Service={} -> No available instances", strategy, serviceId);
            }
        });
    }

    public String getStrategy() {
        return strategy;
    }
}
