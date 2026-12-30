package com.driveaway.maintenance_service.domain;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "client_maintenance_requests")
public class ClientMaintenanceRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 255)
    private String clientId;

    @Column(nullable = false, length = 120)
    private String vehicle;

    @Column(nullable = false, length = 120)
    private String service;

    @Column(nullable = false, length = 120)
    private String agency;

    private Long agenceId;
    private Long pointRetraitId;

    @Column(length = 120)
    private String pointRetrait;

    private Long vehiculeId;

    @Column(nullable = false)
    private LocalDateTime preferredDate;

    @Column(length = 2000)
    private String details;

    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    public Long getId() { return id; }
    public String getClientId() { return clientId; }
    public void setClientId(String clientId) { this.clientId = clientId; }
    public String getVehicle() { return vehicle; }
    public void setVehicle(String vehicle) { this.vehicle = vehicle; }
    public String getService() { return service; }
    public void setService(String service) { this.service = service; }
    public String getAgency() { return agency; }
    public void setAgency(String agency) { this.agency = agency; }
    public Long getAgenceId() { return agenceId; }
    public void setAgenceId(Long agenceId) { this.agenceId = agenceId; }
    public Long getPointRetraitId() { return pointRetraitId; }
    public void setPointRetraitId(Long pointRetraitId) { this.pointRetraitId = pointRetraitId; }
    public String getPointRetrait() { return pointRetrait; }
    public void setPointRetrait(String pointRetrait) { this.pointRetrait = pointRetrait; }
    public Long getVehiculeId() { return vehiculeId; }
    public void setVehiculeId(Long vehiculeId) { this.vehiculeId = vehiculeId; }
    public LocalDateTime getPreferredDate() { return preferredDate; }
    public void setPreferredDate(LocalDateTime preferredDate) { this.preferredDate = preferredDate; }
    public String getDetails() { return details; }
    public void setDetails(String details) { this.details = details; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}
