package com.driveaway.agence.dto;

import com.driveaway.agence.model.StatutAgence;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalTime;

/**
 * Form-binding DTO for Thymeleaf agency creation/editing pages in the Backoffice.
 */
public class AgenceFormDTO {

    private Long id;
    private String nom;
    private String adresse;
    private String ville;
    private String telephone;

    @DateTimeFormat(pattern = "HH:mm")
    private LocalTime heureOuverture = LocalTime.of(8, 0);

    @DateTimeFormat(pattern = "HH:mm")
    private LocalTime heureFermeture = LocalTime.of(19, 0);

    private boolean ouvert24h;
    private String joursOuverture = "LUN,MAR,MER,JEU,VEN,SAM";
    private StatutAgence statut = StatutAgence.ACTIVE;
    private Double latitude;
    private Double longitude;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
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

    public String getVille() {
        return ville;
    }

    public void setVille(String ville) {
        this.ville = ville;
    }

    public String getTelephone() {
        return telephone;
    }

    public void setTelephone(String telephone) {
        this.telephone = telephone;
    }

    public LocalTime getHeureOuverture() {
        return heureOuverture;
    }

    public void setHeureOuverture(LocalTime heureOuverture) {
        this.heureOuverture = heureOuverture;
    }

    public LocalTime getHeureFermeture() {
        return heureFermeture;
    }

    public void setHeureFermeture(LocalTime heureFermeture) {
        this.heureFermeture = heureFermeture;
    }

    public boolean isOuvert24h() {
        return ouvert24h;
    }

    public void setOuvert24h(boolean ouvert24h) {
        this.ouvert24h = ouvert24h;
    }

    public String getJoursOuverture() {
        return joursOuverture;
    }

    public void setJoursOuverture(String joursOuverture) {
        this.joursOuverture = joursOuverture;
    }

    public StatutAgence getStatut() {
        return statut;
    }

    public void setStatut(StatutAgence statut) {
        this.statut = statut;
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
