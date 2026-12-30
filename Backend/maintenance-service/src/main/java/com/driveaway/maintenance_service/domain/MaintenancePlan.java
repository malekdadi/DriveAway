package com.driveaway.maintenance_service.domain;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "maintenance_plans")
public class MaintenancePlan {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long vehiculeId;
    private String operation;
    private Integer frequenceKm;
    private Integer frequenceMois;
    private Integer dernierKm;
    private LocalDate derniereDate;
    private Integer nextKm;
    private LocalDate nextDate;
    private String responsable;
    private boolean active = true;
    private LocalDateTime createdAt = LocalDateTime.now();

    public Long getId(){return id;} public void setId(Long v){id=v;}
    public Long getVehiculeId(){return vehiculeId;} public void setVehiculeId(Long v){vehiculeId=v;}
    public String getOperation(){return operation;} public void setOperation(String v){operation=v;}
    public Integer getFrequenceKm(){return frequenceKm;} public void setFrequenceKm(Integer v){frequenceKm=v;}
    public Integer getFrequenceMois(){return frequenceMois;} public void setFrequenceMois(Integer v){frequenceMois=v;}
    public Integer getDernierKm(){return dernierKm;} public void setDernierKm(Integer v){dernierKm=v;}
    public LocalDate getDerniereDate(){return derniereDate;} public void setDerniereDate(LocalDate v){derniereDate=v;}
    public Integer getNextKm(){return nextKm;} public void setNextKm(Integer v){nextKm=v;}
    public LocalDate getNextDate(){return nextDate;} public void setNextDate(LocalDate v){nextDate=v;}
    public String getResponsable(){return responsable;} public void setResponsable(String v){responsable=v;}
    public boolean isActive(){return active;} public void setActive(boolean v){active=v;}
    public LocalDateTime getCreatedAt(){return createdAt;} public void setCreatedAt(LocalDateTime v){createdAt=v;}
}
