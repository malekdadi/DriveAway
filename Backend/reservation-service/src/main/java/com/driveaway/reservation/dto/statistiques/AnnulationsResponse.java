package com.driveaway.reservation.dto.statistiques;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Annulations des réservations créées pendant la période, avec le détail par motif. */
public record AnnulationsResponse(
        LocalDate debut,
        LocalDate fin,
        long reservationsCreees,
        long reservationsAnnulees,
        BigDecimal tauxAnnulation,
        BigDecimal fraisAnnulationEncaisses,
        List<ParMotif> parMotif
) {
    /**
     * @param motif       CLIENT, EXPIRATION, RESILIATION ou NON_RENSEIGNE (annulations antérieures au suivi du motif)
     * @param pourcentage part de ce motif parmi les annulations, en %
     */
    public record ParMotif(String motif, long nombre, BigDecimal pourcentage, BigDecimal frais) {
    }
}
