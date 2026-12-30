package com.driveaway.vehicule.dto;

import org.springframework.web.multipart.MultipartFile;

import java.util.List;

public class VehiculeFormDTO {
    private Long idVehicule;
    private String immatriculation;
    private String marque;
    private String modele;
    private Integer annee;
    private Integer kilometrage;
    private Integer prixJournalier;
    private String statut;
    private Long idCategorie;
    private Long idAgence;
    private Long idPointRetrait;
    private String images;
    private List<MultipartFile> imageFiles;

    public Long getIdVehicule() { return idVehicule; }
    public void setIdVehicule(Long idVehicule) { this.idVehicule = idVehicule; }

    public String getImmatriculation() { return immatriculation; }
    public void setImmatriculation(String immatriculation) { this.immatriculation = immatriculation; }

    public String getMarque() { return marque; }
    public void setMarque(String marque) { this.marque = marque; }

    public String getModele() { return modele; }
    public void setModele(String modele) { this.modele = modele; }

    public Integer getAnnee() { return annee; }
    public void setAnnee(Integer annee) { this.annee = annee; }

    public Integer getKilometrage() { return kilometrage; }
    public void setKilometrage(Integer kilometrage) { this.kilometrage = kilometrage; }

    public Integer getPrixJournalier() { return prixJournalier; }
    public void setPrixJournalier(Integer prixJournalier) { this.prixJournalier = prixJournalier; }

    public String getStatut() { return statut; }
    public void setStatut(String statut) { this.statut = statut; }

    public Long getIdCategorie() { return idCategorie; }
    public void setIdCategorie(Long idCategorie) { this.idCategorie = idCategorie; }

    public Long getIdAgence() { return idAgence; }
    public void setIdAgence(Long idAgence) { this.idAgence = idAgence; }

    public Long getIdPointRetrait() { return idPointRetrait; }
    public void setIdPointRetrait(Long idPointRetrait) { this.idPointRetrait = idPointRetrait; }

    public String getImages() { return images; }
    public void setImages(String images) { this.images = images; }

    public List<MultipartFile> getImageFiles() { return imageFiles; }
    public void setImageFiles(List<MultipartFile> imageFiles) { this.imageFiles = imageFiles; }
}
