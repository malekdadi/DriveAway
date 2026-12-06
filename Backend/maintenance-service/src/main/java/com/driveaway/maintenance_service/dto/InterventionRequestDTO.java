package com.driveaway.maintenance_service.dto;

import com.driveaway.maintenance_service.domain.StatutIntervention;
import com.driveaway.maintenance_service.domain.TypeIntervention;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Schema(name = "InterventionRequest", description = "Corps de requête pour créer ou modifier une intervention")
public class InterventionRequestDTO {

    @Schema(description = "ID du véhicule concerné (référence vers vehicule-service)", example = "1", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotNull(message = "L'ID du véhicule est obligatoire")
    private Long vehiculeId;

    @Schema(description = "Type d'intervention", example = "VIDANGE", allowableValues = {"PREVENTIVE", "CURATIVE", "CORRECTIVE", "VIDANGE", "FREINS", "PNEUS", "MOTEUR"}, requiredMode = Schema.RequiredMode.REQUIRED)
    @NotNull(message = "Le type d'intervention est obligatoire")
    private TypeIntervention type;

    @Schema(description = "Statut de l'intervention (PLANIFIEE par défaut)", example = "PLANIFIEE", allowableValues = {"PLANIFIEE", "EN_COURS", "TERMINEE", "ANNULEE"})
    private StatutIntervention statut;

    @Schema(description = "Date et heure de l'intervention (maintenant par défaut)", example = "2026-12-05T10:30:00")
    private LocalDateTime dateIntervention;

    @Schema(description = "Kilométrage du véhicule au moment de l'intervention", example = "45000")
    private Integer kilometrage;

    @Schema(description = "Coût total manuel (calculé automatiquement depuis les pièces si elles sont fournies)", example = "250.0")
    private Double coutTotal;

    @Schema(description = "Nom du garage effectuant l'intervention", example = "Garage Express Charguia")
    private String garageNom;

    @Valid
    @Schema(description = "Liste des pièces de rechange utilisées (optionnel)")
    private List<PieceRechangeDTO> pieces = new ArrayList<>();

    public InterventionRequestDTO() {}

    public Long getVehiculeId() { return vehiculeId; }
    public void setVehiculeId(Long vehiculeId) { this.vehiculeId = vehiculeId; }
    public TypeIntervention getType() { return type; }
    public void setType(TypeIntervention type) { this.type = type; }
    public StatutIntervention getStatut() { return statut; }
    public void setStatut(StatutIntervention statut) { this.statut = statut; }
    public LocalDateTime getDateIntervention() { return dateIntervention; }
    public void setDateIntervention(LocalDateTime dateIntervention) { this.dateIntervention = dateIntervention; }
    public Integer getKilometrage() { return kilometrage; }
    public void setKilometrage(Integer kilometrage) { this.kilometrage = kilometrage; }
    public Double getCoutTotal() { return coutTotal; }
    public void setCoutTotal(Double coutTotal) { this.coutTotal = coutTotal; }
    public String getGarageNom() { return garageNom; }
    public void setGarageNom(String garageNom) { this.garageNom = garageNom; }
    public List<PieceRechangeDTO> getPieces() { return pieces; }
    public void setPieces(List<PieceRechangeDTO> pieces) { this.pieces = pieces; }
}
