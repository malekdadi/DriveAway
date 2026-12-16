package com.driveaway.reservation.dto.statistiques;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Classement des véhicules par chiffre d'affaires réel (contrats TERMINE, selon la date de retour). */
public record VehiculesRentablesResponse(
        LocalDate debut,
        LocalDate fin,
        BigDecimal chiffreAffairesTotal,
        List<VehiculeRentable> classement
) {
    public record VehiculeRentable(
            int rang,
            Long vehiculeId,
            long nombreLocations,
            BigDecimal chiffreAffaires,
            BigDecimal revenuMoyenParLocation,
            /** Part du chiffre d'affaires total de la période, en %. */
            BigDecimal partChiffreAffaires
    ) {
    }
}
