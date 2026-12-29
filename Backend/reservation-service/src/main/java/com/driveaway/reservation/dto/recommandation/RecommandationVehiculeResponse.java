package com.driveaway.reservation.dto.recommandation;

import java.util.List;

/**
 * Un véhicule recommandé dans le Top 3 personnalisé.
 */
public record RecommandationVehiculeResponse(
        Long idVehicule,
        String immatriculation,
        String marque,
        String modele,
        String categorie,
        Integer annee,
        Integer kilometrage,
        Integer prixJournalier,
        String statut,
        List<String> images,
        int score,
        String raison
) {
}
