package com.driveaway.agence.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * Projection DTO matching VehiculeResponse exposed by vehicule-service.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record VehiculeDto(
        @JsonProperty("idVehicule") Long idVehicule,
        String immatriculation,
        String marque,
        String modele,
        Integer annee,
        Integer kilometrage,
        String statut,
        List<String> images,
        CategorieSummary categorie,
        @JsonProperty("idAgence") Long idAgence,
        @JsonProperty("idPointRetrait") Long idPointRetrait
) {
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record CategorieSummary(
            @JsonProperty("idCategorie") Long idCategorie,
            String nom
    ) {
    }
}
