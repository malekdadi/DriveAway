package com.driveaway.vehicule.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.*;

@Schema(description = "Data used to create or update a vehicle")
public record VehiculeRequest(

        @Schema(description = "License plate", example = "TU-1234-AB")
        @NotBlank(message = "L'immatriculation est obligatoire")
        @Size(min = 3, max = 20, message = "L'immatriculation doit contenir entre 3 et 20 caractères")
        @Pattern(regexp = "^(?=.*\\p{N})[\\p{L}\\p{M}\\p{N} .\\/-]{3,20}$",
                message = "L'immatriculation doit contenir au moins un chiffre et uniquement lettres/chiffres")
        String immatriculation,

        @Schema(description = "Brand", example = "Renault")
        @NotBlank(message = "La marque est obligatoire")
        @Size(min = 2, max = 50, message = "La marque doit contenir entre 2 et 50 caractères")
        @Pattern(regexp = "^[\\p{L}\\p{M}][\\p{L}\\p{M}\\s'\\-&]{1,49}$",
                message = "La marque ne doit contenir que des lettres (pas de chiffres)")
        String marque,

        @Schema(description = "Model", example = "Clio")
        @NotBlank(message = "Le modèle est obligatoire")
        @Size(max = 50, message = "Le modèle ne doit pas dépasser 50 caractères")
        @Pattern(regexp = "^(?=.*[\\p{L}\\p{N}])[\\p{L}\\p{M}\\p{N}\\s'\\-.+/]{1,50}$",
                message = "Le modèle contient des caractères invalides")
        String modele,

        @Schema(description = "Year of manufacture", example = "2023")
        @NotNull(message = "L'année est obligatoire")
        @Min(value = 1980, message = "L'année doit être >= 1980")
        @Max(value = 2030, message = "L'année doit être <= 2030")
        Integer annee,

        @Schema(description = "Current mileage in km", example = "15000")
        @NotNull(message = "Le kilométrage est obligatoire")
        @Min(value = 0, message = "Le kilométrage ne peut pas être négatif")
        @Max(value = 2000000, message = "Le kilométrage ne peut pas dépasser 2 000 000 km")
        Integer kilometrage,

        @Schema(description = "Vehicle status", example = "DISPONIBLE")
        @NotBlank(message = "Le statut est obligatoire")
        @Pattern(regexp = "^(DISPONIBLE|LOUE|EN_MAINTENANCE|HORS_SERVICE)$",
                message = "Statut invalide (DISPONIBLE, LOUE, EN_MAINTENANCE, HORS_SERVICE)")
        String statut,

        @Schema(description = "Category ID", example = "1")
        @NotNull(message = "L'identifiant de la catégorie est obligatoire")
        @Positive(message = "L'identifiant de la catégorie doit être positif")
        Long idCategorie,

        @Schema(description = "Daily rental rate in TND (optional)", example = "145")
        @Min(value = 1, message = "Le tarif journalier doit être >= 1 DT")
        @Max(value = 100000, message = "Le tarif journalier ne peut pas dépasser 100 000 DT")
        Integer prixJournalier,

        @Schema(description = "Assigned agency ID (optional)", example = "1")
        @Positive(message = "L'identifiant de l'agence doit être positif")
        Long idAgence,

        @Schema(description = "Assigned pickup point ID (optional)", example = "1")
        @Positive(message = "L'identifiant du point de retrait doit être positif")
        Long idPointRetrait
) {
    /** Backward-compatible 7-argument constructor without prixJournalier/agency. */
    public VehiculeRequest(
            String immatriculation,
            String marque,
            String modele,
            Integer annee,
            Integer kilometrage,
            String statut,
            Long idCategorie) {
        this(immatriculation, marque, modele, annee, kilometrage, statut, idCategorie, null, null, null);
    }

    /** Backward-compatible 8-argument constructor without agency assignment. */
    public VehiculeRequest(
            String immatriculation,
            String marque,
            String modele,
            Integer annee,
            Integer kilometrage,
            String statut,
            Long idCategorie,
            Integer prixJournalier) {
        this(immatriculation, marque, modele, annee, kilometrage, statut, idCategorie, prixJournalier, null, null);
    }
}
