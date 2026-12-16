package com.driveaway.reservation.dto.options;

import com.driveaway.reservation.model.ConducteurSupplementaire;

import java.math.BigDecimal;
import java.util.List;

/**
 * @param plafonne true si le plafond a été appliqué (location longue)
 */
public record LigneOptionResponse(
        String code,
        String libelle,
        int quantite,
        BigDecimal prixJournalier,
        BigDecimal plafond,
        boolean plafonne,
        BigDecimal montant,
        List<ConducteurSupplementaire> conducteurs
) {
}
