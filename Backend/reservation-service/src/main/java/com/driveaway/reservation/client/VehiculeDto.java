package com.driveaway.reservation.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/** Véhicule tel que renvoyé par vehicule-service (GET /api/vehicules/{id} et GET /api/vehicules). */
@JsonIgnoreProperties(ignoreUnknown = true)
public record VehiculeDto(
        @JsonProperty("idVehicule") Long idVehicule,
        String immatriculation,
        String marque,
        String modele,
        Integer kilometrage,
        /** "DISPONIBLE", "LOUE", "EN_MAINTENANCE"... */
        String statut,
        /** Catégorie (Citadine, Compacte, Berline, SUV...), utilisée pour le surclassement. */
        Categorie categorie,
        Integer annee,
        Integer prixJournalier,
        List<String> images
) {

    public VehiculeDto(Long idVehicule, String immatriculation, String marque, String modele,
                       Integer kilometrage, String statut, Categorie categorie) {
        this(idVehicule, immatriculation, marque, modele, kilometrage, statut, categorie, null, null, List.of());
    }

    /** Catégorie telle que renvoyée par vehicule-service. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Categorie(Long idCategorie, String nom) {
    }

    /** Nom de la catégorie, ou null si le véhicule n'en a pas. */
    public String nomCategorie() {
        return categorie == null ? null : categorie.nom();
    }
}
