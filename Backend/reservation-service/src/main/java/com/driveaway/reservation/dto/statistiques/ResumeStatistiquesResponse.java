package com.driveaway.reservation.dto.statistiques;

import com.driveaway.reservation.dto.ChiffreAffairesResponse;

import java.time.LocalDate;

/** Tous les indicateurs d'une période en un seul appel (page d'accueil du tableau de bord). */
public record ResumeStatistiquesResponse(
        LocalDate debut,
        LocalDate fin,
        ChiffreAffairesResponse chiffreAffaires,
        OccupationResponse occupation,
        VehiculesRentablesResponse top5VehiculesRentables,
        DureeLocationResponse dureeLocations,
        AnnulationsResponse annulations
) {
}
