package com.driveaway.maintenance_service.client;

import com.driveaway.maintenance_service.dto.ReservationConflitDTO;
import org.springframework.stereotype.Component;

@Component
public class ReservationClientFallback implements ReservationClient {
    @Override
    public ReservationConflitDTO verifierConflit(Long vehiculeId) {
        System.err.println("[FALLBACK] reservation-service indisponible : immobilisation locale en mode dégradé pour vehiculeId=" + vehiculeId);
        return new ReservationConflitDTO(null, vehiculeId, false, "Mode dégradé : service Réservations indisponible");
    }
}
