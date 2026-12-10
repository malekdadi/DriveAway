package com.driveaway.maintenance_service.client;

import com.driveaway.maintenance_service.dto.VehiculeDTO;
import org.springframework.stereotype.Component;

@Component
public class VehiculeClientFallback implements VehiculeClient {
    @Override
    public VehiculeDTO getVehiculeById(Long id) {
        System.err.println("[FALLBACK] vehicule-service indisponible : mode dégradé pour vehiculeId=" + id);
        return new VehiculeDTO(id, "Inconnu", "Inconnu", "N/A", null, "INCONNU", null);
    }
}
