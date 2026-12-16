package com.driveaway.reservation.dto.options;

import com.driveaway.reservation.model.OptionLocation;

import java.math.BigDecimal;

public record OptionCatalogueResponse(
        String code,
        String libelle,
        BigDecimal prixJournalier,
        BigDecimal plafond,
        int quantiteMax,
        boolean stockLimite,
        boolean conducteurRequis,
        boolean actif
) {
    public static OptionCatalogueResponse from(OptionLocation o) {
        return new OptionCatalogueResponse(o.getCode(), o.getLibelle(), o.getPrixJournalier(), o.getPlafond(),
                o.getQuantiteMax(), o.isStockLimite(), o.isConducteurRequis(), o.isActif());
    }
}
