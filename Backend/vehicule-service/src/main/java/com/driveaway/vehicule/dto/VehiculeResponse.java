package com.driveaway.vehicule.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

@Schema(description = "Vehicle returned by the API")
public record VehiculeResponse(

        @Schema(example = "1")
        Long idVehicule,

        @Schema(example = "TU-1234-AB")
        String immatriculation,

        @Schema(example = "Renault")
        String marque,

        @Schema(example = "Clio")
        String modele,

        @Schema(example = "2023")
        Integer annee,

        @Schema(example = "15000")
        Integer kilometrage,

        @Schema(example = "145")
        Integer prixJournalier,

        @Schema(example = "DISPONIBLE")
        String statut,

        @Schema(description = "Image URLs")
        List<String> images,

        @Schema(description = "Category info")
        CategorieResponse categorie,

        @Schema(example = "1", description = "Assigned agency ID")
        Long idAgence,

        @Schema(example = "1", description = "Assigned pickup point ID")
        Long idPointRetrait
) {
    public VehiculeResponse(
            Long idVehicule,
            String immatriculation,
            String marque,
            String modele,
            Integer annee,
            Integer kilometrage,
            Integer prixJournalier,
            String statut,
            List<String> images,
            CategorieResponse categorie) {
        this(idVehicule, immatriculation, marque, modele, annee, kilometrage, prixJournalier, statut, images, categorie, null, null);
    }
}
