package com.driveaway.agence.dto;

import com.driveaway.agence.model.TypePointRetrait;

/**
 * Form-binding DTO for Thymeleaf pickup/return point pages in the Backoffice.
 */
public class PointRetraitFormDTO {

    private Long id;
    private Long agenceId;
    private String nom;
    private String adresse;
    private TypePointRetrait typePoint = TypePointRetrait.CENTRE_VILLE;
    private boolean retraitAutorise = true;
    private boolean retourAutorise = true;
    private boolean autreVilleAutorise;
    private boolean actif = true;
    private Integer capaciteMax = 20;
    private String instructionsAcces;
    private Double latitude;
    private Double longitude;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getAgenceId() {
        return agenceId;
    }

    public void setAgenceId(Long agenceId) {
        this.agenceId = agenceId;
    }

    public String getNom() {
        return nom;
    }

    public void setNom(String nom) {
        this.nom = nom;
    }

    public String getAdresse() {
        return adresse;
    }

    public void setAdresse(String adresse) {
        this.adresse = adresse;
    }

    public TypePointRetrait getTypePoint() {
        return typePoint;
    }

    public void setTypePoint(TypePointRetrait typePoint) {
        this.typePoint = typePoint;
    }

    public boolean isRetraitAutorise() {
        return retraitAutorise;
    }

    public void setRetraitAutorise(boolean retraitAutorise) {
        this.retraitAutorise = retraitAutorise;
    }

    public boolean isRetourAutorise() {
        return retourAutorise;
    }

    public void setRetourAutorise(boolean retourAutorise) {
        this.retourAutorise = retourAutorise;
    }

    public boolean isAutreVilleAutorise() {
        return autreVilleAutorise;
    }

    public void setAutreVilleAutorise(boolean autreVilleAutorise) {
        this.autreVilleAutorise = autreVilleAutorise;
    }

    public boolean isActif() {
        return actif;
    }

    public void setActif(boolean actif) {
        this.actif = actif;
    }

    public Integer getCapaciteMax() {
        return capaciteMax;
    }

    public void setCapaciteMax(Integer capaciteMax) {
        this.capaciteMax = capaciteMax;
    }

    public String getInstructionsAcces() {
        return instructionsAcces;
    }

    public void setInstructionsAcces(String instructionsAcces) {
        this.instructionsAcces = instructionsAcces;
    }

    public Double getLatitude() {
        return latitude;
    }

    public void setLatitude(Double latitude) {
        this.latitude = latitude;
    }

    public Double getLongitude() {
        return longitude;
    }

    public void setLongitude(Double longitude) {
        this.longitude = longitude;
    }
}
