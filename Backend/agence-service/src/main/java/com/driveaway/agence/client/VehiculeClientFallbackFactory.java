package com.driveaway.agence.client;

import com.driveaway.agence.exception.ResourceNotFoundException;
import feign.FeignException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.openfeign.FallbackFactory;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Resilience4j fallback for vehicule-service calls.
 * Returns null from list methods so callers can trigger Gateway fallback or detect degraded mode.
 */
@Component
public class VehiculeClientFallbackFactory implements FallbackFactory<VehiculeClient> {

    private static final Logger log = LoggerFactory.getLogger(VehiculeClientFallbackFactory.class);

    @Override
    public VehiculeClient create(Throwable cause) {
        return new VehiculeClient() {
            @Override
            public List<VehiculeDto> getAllVehicules() {
                log.warn("vehicule-service indisponible via Eureka pour /api/vehicules : {}", cause.toString());
                return null;
            }

            @Override
            public List<VehiculeDto> getVehiculesDisponibles() {
                log.warn("vehicule-service indisponible (mode degrade actif) : {}", cause.toString());
                return null;
            }

            @Override
            public VehiculeDto getVehiculeById(Long id) {
                if (cause instanceof FeignException.NotFound) {
                    throw new ResourceNotFoundException("Vehicule introuvable dans vehicule-service : " + id);
                }
                log.warn("vehicule-service indisponible lors de la verification du vehicule {} : {}", id, cause.toString());
                return null;
            }
        };
    }
}
