package com.driveaway.reservation.dto.recommandation;

import java.util.List;

/**
 * Réponse Top 3 des véhicules recommandés par Gemini 2.5 Flash (ou repli déterministe).
 */
public record RecommandationTopResponse(
        String modeleIa,
        boolean utiliseIa,
        int totalReservationsAnalysees,
        String resumeProfil,
        List<RecommandationVehiculeResponse> top3
) {
}
