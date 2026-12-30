package com.driveaway.maintenance_service.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

@JsonIgnoreProperties(ignoreUnknown = true)
public record VehiculeDTO(
        @JsonProperty("idVehicule") Long idVehicule,
        String marque,
        String modele,
        String immatriculation,
        Integer kilometrage,
        String statut,
        Double valeurResiduelle,
        Long idAgence,
        Long idPointRetrait
) {
    public VehiculeDTO(Long idVehicule, String marque, String modele, String immatriculation,
                       Integer kilometrage, String statut, Double valeurResiduelle) {
        this(idVehicule, marque, modele, immatriculation, kilometrage, statut, valeurResiduelle, null, null);
    }
}
