package com.driveaway.agence.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import java.util.List;

/**
 * OpenFeign client resolved via Eureka to query vehicule-service.
 */
@FeignClient(
        name = "vehicule-service",
        path = "/api/vehicules",
        fallbackFactory = VehiculeClientFallbackFactory.class
)
public interface VehiculeClient {

    @GetMapping
    List<VehiculeDto> getAllVehicules();

    @GetMapping("/disponibles")
    List<VehiculeDto> getVehiculesDisponibles();

    @GetMapping("/{id}")
    VehiculeDto getVehiculeById(@PathVariable("id") Long id);
}
