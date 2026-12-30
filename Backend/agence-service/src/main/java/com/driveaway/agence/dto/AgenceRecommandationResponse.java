package com.driveaway.agence.dto;

import java.util.List;

public record AgenceRecommandationResponse(
        int rang,
        int scoreTotal,
        String badge,
        Double distanceKm,
        boolean ouverteAuCreneau,
        String raisonOuverture,
        int vehiculesDisponibles,
        boolean modeDegradeVehicules,
        PointRetraitResponse pointOptimal,
        List<CritereScoreDto> criteres,
        AgenceResponse agence
) {
}
