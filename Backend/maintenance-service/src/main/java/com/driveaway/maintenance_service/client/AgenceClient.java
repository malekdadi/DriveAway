package com.driveaway.maintenance_service.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import java.util.List;
import java.util.Map;

@FeignClient(
        name = "agence-service",
        path = "/api/agences",
        fallbackFactory = AgenceClientFallbackFactory.class
)
public interface AgenceClient {

    @GetMapping("/{id}")
    Map<String, Object> getAgence(@PathVariable("id") Long id);

    @GetMapping("/{agenceId}/points/{pointId}")
    Map<String, Object> getPointRetrait(@PathVariable("agenceId") Long agenceId, @PathVariable("pointId") Long pointId);

    @GetMapping
    List<Map<String, Object>> listerAgences();
}
