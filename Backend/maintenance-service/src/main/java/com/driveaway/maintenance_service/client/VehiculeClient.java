package com.driveaway.maintenance_service.client;

import com.driveaway.maintenance_service.dto.VehiculeDTO;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

@FeignClient(name = "vehicule-service", path = "/api/vehicules", fallback = VehiculeClientFallback.class)
public interface VehiculeClient {
    @GetMapping("/{id}")
    VehiculeDTO getVehiculeById(@PathVariable("id") Long id);
}
