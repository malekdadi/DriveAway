package com.driveaway.reservation.dto.recommandation;

import java.util.List;

/**
 * Préférences et choix récents observés pour un client authentifié afin de calculer son Top 3.
 */
public record RecommandationRequest(
        Long clientId,
        List<String> categoriesPreferees,
        List<String> marquesPreferees,
        List<String> recherches,
        List<Long> vehiculesConsultes,
        Integer budgetMax
) {
    public List<String> categoriesPrefereesOrEmpty() {
        return categoriesPreferees == null ? List.of() : categoriesPreferees;
    }

    public List<String> marquesPrefereesOrEmpty() {
        return marquesPreferees == null ? List.of() : marquesPreferees;
    }

    public List<String> recherchesOrEmpty() {
        return recherches == null ? List.of() : recherches;
    }

    public List<Long> vehiculesConsultesOrEmpty() {
        return vehiculesConsultes == null ? List.of() : vehiculesConsultes;
    }
}
