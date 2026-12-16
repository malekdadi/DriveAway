package com.driveaway.gateway.controller;

import com.driveaway.gateway.filter.LoggingGlobalFilter;
import com.driveaway.gateway.model.GatewayTrafficLog;
import org.springframework.cloud.client.discovery.DiscoveryClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

import java.util.*;

@RestController
@RequestMapping("/api/gateway")
public class GatewayDashboardController {

    private final DiscoveryClient discoveryClient;

    public GatewayDashboardController(DiscoveryClient discoveryClient) {
        this.discoveryClient = discoveryClient;
    }

    @GetMapping("/logs")
    public Mono<List<GatewayTrafficLog>> getLogs() {
        return Mono.just(new ArrayList<>(LoggingGlobalFilter.RECENT_LOGS));
    }

    @GetMapping("/status")
    public Mono<Map<String, Object>> getStatus() {
        Map<String, Object> status = new HashMap<>();
        List<String> services = discoveryClient.getServices();
        status.put("servicesCount", services.size());
        status.put("services", services);
        status.put("totalLogs", LoggingGlobalFilter.RECENT_LOGS.size());
        status.put("timestamp", System.currentTimeMillis());
        return Mono.just(status);
    }
}
