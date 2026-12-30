package com.driveaway.maintenance_service.domain;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "maintenance_quotes")
public class Quote {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long interventionId;
    private String garageNom;
    private Double prixPieces;
    private Double mainOeuvre;
    private Double prixTotal;
    private Integer delaiJours;
    private Integer garantieMois;
    private Double qualiteGarage;
    private boolean selected;
    private LocalDateTime createdAt = LocalDateTime.now();

    public Long getId(){return id;} public void setId(Long v){id=v;}
    public Long getInterventionId(){return interventionId;} public void setInterventionId(Long v){interventionId=v;}
    public String getGarageNom(){return garageNom;} public void setGarageNom(String v){garageNom=v;}
    public Double getPrixPieces(){return prixPieces;} public void setPrixPieces(Double v){prixPieces=v;}
    public Double getMainOeuvre(){return mainOeuvre;} public void setMainOeuvre(Double v){mainOeuvre=v;}
    public Double getPrixTotal(){return prixTotal;} public void setPrixTotal(Double v){prixTotal=v;}
    public Integer getDelaiJours(){return delaiJours;} public void setDelaiJours(Integer v){delaiJours=v;}
    public Integer getGarantieMois(){return garantieMois;} public void setGarantieMois(Integer v){garantieMois=v;}
    public Double getQualiteGarage(){return qualiteGarage;} public void setQualiteGarage(Double v){qualiteGarage=v;}
    public boolean isSelected(){return selected;} public void setSelected(boolean v){selected=v;}
    public LocalDateTime getCreatedAt(){return createdAt;} public void setCreatedAt(LocalDateTime v){createdAt=v;}
}
