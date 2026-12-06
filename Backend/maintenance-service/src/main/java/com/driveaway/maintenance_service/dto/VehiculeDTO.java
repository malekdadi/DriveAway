package com.driveaway.maintenance_service.dto;

public record VehiculeDTO(
        Long id,
        String marque,
        String modele,
        String immatriculation,
        Double valeurResiduelle
) {}
