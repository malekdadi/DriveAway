package com.driveaway.agence.dto;

import com.driveaway.agence.client.VehiculeDto;

import java.util.List;

/**
 * Combines agency operational status with live available vehicles fetched from vehicule-service via OpenFeign.
 */
public record AgenceFlotteDisponibleResponse(
        Long agenceId,
        String agenceNom,
        String ville,
        boolean agenceActive,
        int pointsRetraitActifs,
        int vehiculesDisponiblesCount,
        List<VehiculeDto> vehiculesDisponibles,
        boolean modeDegrade,
        String sourceService
) {
}
