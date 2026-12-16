package com.driveaway.reservation.dto.statistiques;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Durée réelle des locations terminées sur la période (du départ effectif au retour effectif, bornes incluses),
 * et ponctualité des retours.
 */
public record DureeLocationResponse(
        LocalDate debut,
        LocalDate fin,
        long nombreLocations,
        BigDecimal dureeMoyenneJours,
        long nombreRetoursEnRetard,
        BigDecimal pourcentageRetoursEnRetard,
        /** Retard moyen des seuls retours en retard, en jours. */
        BigDecimal retardMoyenJours
) {
}
