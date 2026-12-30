package com.driveaway.maintenance_service.client;

import com.driveaway.maintenance_service.exception.ResourceNotFoundException;
import feign.FeignException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.openfeign.FallbackFactory;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

@Component
public class AgenceClientFallbackFactory implements FallbackFactory<AgenceClient> {

    private static final Logger log = LoggerFactory.getLogger(AgenceClientFallbackFactory.class);

    @Override
    public AgenceClient create(Throwable cause) {
        return new AgenceClient() {
            @Override
            public Map<String, Object> getAgence(Long id) {
                if (cause instanceof FeignException.NotFound) {
                    throw new ResourceNotFoundException("Agence introuvable : id=" + id);
                }
                log.warn("agence-service indisponible (agence {}): {}", id, cause.getMessage());
                return null;
            }

            @Override
            public Map<String, Object> getPointRetrait(Long agenceId, Long pointId) {
                if (cause instanceof FeignException.NotFound) {
                    throw new ResourceNotFoundException("Point de retrait introuvable : id=" + pointId);
                }
                log.warn("agence-service indisponible (point {}): {}", pointId, cause.getMessage());
                return null;
            }

            @Override
            public List<Map<String, Object>> listerAgences() {
                return List.of();
            }
        };
    }
}
