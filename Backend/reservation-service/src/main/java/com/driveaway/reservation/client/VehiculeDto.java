package com.driveaway.reservation.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/** Véhicule tel que renvoyé par vehicule-service (GET /api/vehicules/{id}). */
@JsonIgnoreProperties(ignoreUnknown = true)
public record VehiculeDto(
        @JsonProperty("idVehicule") Long idVehicule,
        String immatriculation,
        String marque,
        String modele,
        Integer kilometrage,
        /** "DISPONIBLE", "LOUE", "EN_MAINTENANCE"... */
        String statut
) {
}
