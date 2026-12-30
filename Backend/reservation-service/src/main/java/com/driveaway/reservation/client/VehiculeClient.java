package com.driveaway.reservation.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

/** Appels vers vehicule-service (résolu via Eureka). */
@FeignClient(name = "vehicule-service", path = "/api/vehicules",
        fallbackFactory = VehiculeClientFallbackFactory.class)
public interface VehiculeClient {

    String STATUT_DISPONIBLE = "DISPONIBLE";
    String STATUT_LOUE = "LOUE";
    String STATUT_EN_MAINTENANCE = "EN_MAINTENANCE";

    @GetMapping("/{id}")
    VehiculeDto getVehicule(@PathVariable("id") Long id);

    /** Toute la flotte, avec catégorie et statut (surclassement). */
    @GetMapping
    List<VehiculeDto> listerVehicules();

    @PatchMapping("/{id}/statut")
    void changerStatut(@PathVariable("id") Long id, @RequestParam("statut") String statut);

    @PatchMapping("/{id}/kilometrage")
    void changerKilometrage(@PathVariable("id") Long id, @RequestParam("kilometrage") Integer kilometrage);

    @PatchMapping("/{id}/localisation")
    void changerLocalisation(@PathVariable("id") Long id,
                             @RequestParam(value = "idAgence", required = false) Long idAgence,
                             @RequestParam(value = "idPointRetrait", required = false) Long idPointRetrait);
}
