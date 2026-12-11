package com.driveaway.agence.dto;

import java.util.List;

/**
 * Unified geospatial payload exposing geocoded agencies, pickup/return points, and vehicles for interactive map rendering.
 */
public record CarteReseauResponse(
        int totalAgences,
        int totalPointsRetrait,
        int totalVehicules,
        boolean modeDegrade,
        String sourceService,
        String noteAffectation,
        List<AgenceMarker> agences,
        List<PointMarker> pointsRetrait,
        List<VehiculeMarker> vehicules
) {
    public record AgenceMarker(
            Long id,
            String nom,
            String ville,
            String adresse,
            String telephone,
            String statut,
            boolean ouvert24h,
            boolean ouverteMaintenant,
            int nombrePointsRetrait,
            int vehiculesRattachesCount,
            double latitude,
            double longitude
    ) {
    }

    public record PointMarker(
            Long id,
            Long agenceId,
            String agenceNom,
            String agenceVille,
            String nom,
            String adresse,
            String typePoint,
            boolean retraitAutorise,
            boolean retourAutorise,
            boolean autreVilleAutorise,
            boolean actif,
            Integer capaciteMax,
            double latitude,
            double longitude
    ) {
    }

    public record VehiculeMarker(
            Long idVehicule,
            String immatriculation,
            String marque,
            String modele,
            Integer annee,
            Integer kilometrage,
            String statut,
            String categorieNom,
            String imageUrl,
            Long agenceId,
            String agenceNom,
            String agenceVille,
            String pointRetraitNom,
            double latitude,
            double longitude
    ) {
    }
}
