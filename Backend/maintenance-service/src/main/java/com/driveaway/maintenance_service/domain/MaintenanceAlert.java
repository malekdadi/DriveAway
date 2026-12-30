package com.driveaway.maintenance_service.domain;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "maintenance_alerts")
public class MaintenanceAlert {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long vehiculeId;
    private String operation;
    private String typeAlerte;
    private String priorite;
    private String message;
    private Integer currentKm;
    private Integer nextKm;
    private Integer retardKm;
    private LocalDateTime createdAt = LocalDateTime.now();
    private boolean resolved;

    public Long getId(){return id;} public void setId(Long v){id=v;}
    public Long getVehiculeId(){return vehiculeId;} public void setVehiculeId(Long v){vehiculeId=v;}
    public String getOperation(){return operation;} public void setOperation(String v){operation=v;}
    public String getTypeAlerte(){return typeAlerte;} public void setTypeAlerte(String v){typeAlerte=v;}
    public String getPriorite(){return priorite;} public void setPriorite(String v){priorite=v;}
    public String getMessage(){return message;} public void setMessage(String v){message=v;}
    public Integer getCurrentKm(){return currentKm;} public void setCurrentKm(Integer v){currentKm=v;}
    public Integer getNextKm(){return nextKm;} public void setNextKm(Integer v){nextKm=v;}
    public Integer getRetardKm(){return retardKm;} public void setRetardKm(Integer v){retardKm=v;}
    public LocalDateTime getCreatedAt(){return createdAt;} public void setCreatedAt(LocalDateTime v){createdAt=v;}
    public boolean isResolved(){return resolved;} public void setResolved(boolean v){resolved=v;}
}
