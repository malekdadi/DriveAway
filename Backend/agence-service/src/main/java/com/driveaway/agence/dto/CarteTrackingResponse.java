package com.driveaway.agence.dto;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Real-time GPS telemetry snapshot for fleet tracking on the Backoffice map.
 */
public record CarteTrackingResponse(
        LocalDateTime timestamp,
        boolean running,
        int speedMultiplier,
        boolean demoWhenOffline,
        int intervalMs,
        int totalTracked,
        int activeMovingCount,
        boolean modeDegrade,
        String sourceService,
        List<LiveVehiculePosition> vehicules
) {
    public record LiveVehiculePosition(
            Long idVehicule,
            String immatriculation,
            String marque,
            String modele,
            Integer annee,
            Integer kilometrage,
            String statut,
            String categorieNom,
            String imageUrl,
            double latitude,
            double longitude,
            int vitesseKmh,
            int capDegres,
            boolean enMouvement,
            String trajet,
            String agenceDepartNom,
            String agenceArriveeNom,
            String agenceVille,
            String routingMode,
            List<double[]> trail
    ) {
    }
}
