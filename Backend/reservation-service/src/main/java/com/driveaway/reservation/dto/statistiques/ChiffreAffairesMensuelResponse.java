package com.driveaway.reservation.dto.statistiques;

import java.math.BigDecimal;
import java.util.List;

/** Chiffre d'affaires d'une année, mois par mois (12 lignes, 0 pour un mois sans contrat terminé). */
public record ChiffreAffairesMensuelResponse(
        int annee,
        long nombreContrats,
        BigDecimal chiffreAffairesTotal,
        List<Mois> mois
) {
    public record Mois(int mois, String libelle, long nombreContrats, BigDecimal chiffreAffaires) {
    }
}
