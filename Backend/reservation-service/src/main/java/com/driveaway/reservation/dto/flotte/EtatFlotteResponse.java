package com.driveaway.reservation.dto.flotte;

import com.driveaway.reservation.model.StatutAgence;

import java.time.LocalDate;
import java.util.List;

/**
 * Bilan des agences à une date, sur un horizon de jours à venir, et transferts conseillés
 * des agences en EXCEDENT vers les agences en DEFICIT.
 * Seuls les véhicules connus par leurs réservations sont comptés.
 */
public record EtatFlotteResponse(
        LocalDate date,
        int horizonJours,
        List<BilanAgence> agences,
        List<SuggestionTransfert> suggestions
) {
    /**
     * Le stock de l'agence est suivi jour par jour sur l'horizon : chaque matin les départs partent,
     * chaque soir les retours arrivent. stockMinimumPrevu est le point le plus bas atteint.
     * Négatif : il manquera des véhicules (DEFICIT) ; élevé : des véhicules restent inutilisés (EXCEDENT).
     *
     * @param vehiculesPresents véhicules garés dans l'agence le soir de "date"
     * @param retoursPrevus     véhicules rendus dans l'agence pendant l'horizon
     * @param departsPrevus     locations qui partent de l'agence pendant l'horizon
     * @param stockMinimumPrevu plus petit nombre de véhicules sur place pendant l'horizon
     */
    public record BilanAgence(Long agenceId, long vehiculesPresents, long retoursPrevus, long departsPrevus,
                              long stockMinimumPrevu, StatutAgence statut) {
    }

    /** Déplacer "nombreVehicules" véhicules d'une agence en excédent vers une agence en déficit. */
    public record SuggestionTransfert(Long agenceSourceId, Long agenceDestinationId, long nombreVehicules) {
    }
}
