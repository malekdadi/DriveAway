package com.driveaway.maintenance_service.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

@Schema(name = "PieceRechange", description = "Pièce de rechange utilisée lors d'une intervention")
public class PieceRechangeDTO {

    @Schema(description = "Référence de la pièce", example = "FLT-HUILE-01", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "La référence de la pièce est obligatoire")
    private String reference;

    @Schema(description = "Désignation complète de la pièce", example = "Filtre à huile moteur", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "La désignation est obligatoire")
    private String designation;

    @Schema(description = "Quantité utilisée", example = "1", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotNull(message = "La quantité est obligatoire")
    private Integer quantite;

    @Schema(description = "Prix unitaire en DT", example = "35.0", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotNull(message = "Le prix unitaire est obligatoire")
    private Double prixUnitaire;

    public String getReference() { return reference; }
    public void setReference(String reference) { this.reference = reference; }
    public String getDesignation() { return designation; }
    public void setDesignation(String designation) { this.designation = designation; }
    public Integer getQuantite() { return quantite; }
    public void setQuantite(Integer quantite) { this.quantite = quantite; }
    public Double getPrixUnitaire() { return prixUnitaire; }
    public void setPrixUnitaire(Double prixUnitaire) { this.prixUnitaire = prixUnitaire; }
}
