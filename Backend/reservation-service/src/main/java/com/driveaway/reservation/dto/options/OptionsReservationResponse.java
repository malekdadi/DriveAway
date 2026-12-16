package com.driveaway.reservation.dto.options;

import java.math.BigDecimal;
import java.util.List;

/**
 * @param montantOptions total des options
 * @param montantEstime  nouveau montant de la réservation (location + aller simple + options)
 */
public record OptionsReservationResponse(
        Long reservationId,
        long nombreJours,
        List<LigneOptionResponse> lignes,
        BigDecimal montantOptions,
        BigDecimal montantEstime
) {
}
