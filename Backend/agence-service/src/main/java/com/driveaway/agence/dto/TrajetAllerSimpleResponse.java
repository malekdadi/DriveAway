package com.driveaway.agence.dto;

import java.util.List;

public record TrajetAllerSimpleResponse(
        Long agenceDepartId,
        String agenceDepartNom,
        String agenceDepartVille,
        Long agenceRetourId,
        String agenceRetourNom,
        String agenceRetourVille,
        boolean memeAgence,
        boolean allerSimpleAutorise,
        String raison,
        double distanceRouteKm,
        int dureeMinutes,
        String modeCalcul,
        double fraisAllerSimpleDt,
        PointRetraitResponse pointDepartOptimal,
        PointRetraitResponse pointRetourOptimal,
        List<double[]> trace
) {
}
