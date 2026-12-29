package com.driveaway.reservation.dto.statistiques;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Taux d'occupation sur une période : part des jours où les véhicules étaient réservés
 * (réservations CONFIRMEE ou TERMINEE, seuls les jours compris dans la période comptent).
 * Seuls les véhicules ayant au moins une réservation sur la période apparaissent dans la liste,
 * mais le taux global est calculé sur toute la flotte (nombreVehiculesFlotte).
 *
 * @param nombreVehiculesFlotte véhicules de vehicule-service (ou, s'il ne répond pas, véhicules réservés)
 */
public record OccupationResponse(
        LocalDate debut,
        LocalDate fin,
        long joursPeriode,
        long nombreVehiculesFlotte,
        BigDecimal tauxOccupationGlobal,
        List<ParVehicule> vehicules,
        List<ParAgence> agences
) {
    /** Occupation d'un véhicule, du plus occupé au moins occupé. */
    public record ParVehicule(Long vehiculeId, long nombreReservations, long joursLoues, BigDecimal tauxOccupation) {
    }

    /** Occupation des véhicules retirés dans une agence. */
    public record ParAgence(Long agenceId, long nombreVehicules, long nombreReservations, long joursLoues,
                            BigDecimal tauxOccupation) {
    }
}
