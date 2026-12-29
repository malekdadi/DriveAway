package com.driveaway.reservation.controller;

import com.driveaway.reservation.dto.SurclassementResponse;
import com.driveaway.reservation.model.MotifSurclassement;
import com.driveaway.reservation.service.SurclassementService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@Tag(name = "Surclassement", description = "Remplacement du véhicule réservé (même catégorie ou supérieure) au même prix")
@RestController
@RequestMapping("/api/reservations")
public class SurclassementController {

    private final SurclassementService service;

    public SurclassementController(SurclassementService service) {
        this.service = service;
    }

    @Operation(summary = "Remplacer le véhicule d'une réservation",
            description = "Cherche un véhicule libre de la même catégorie, sinon de la catégorie supérieure "
                    + "la plus proche (le moins kilométré en premier). Le prix ne change pas. "
                    + "409 si aucun véhicule ne convient ou si un contrat existe déjà.")
    @ApiResponse(responseCode = "200", description = "Voiture remplacée au même prix")
    @ApiResponse(responseCode = "404", description = "Réservation introuvable")
    @ApiResponse(responseCode = "409", description = "Aucune voiture ne convient, ou contrat déjà signé")
    @ApiResponse(responseCode = "503", description = "Le service véhicules ne répond pas")
    @PostMapping("/{id}/surclassement")
    public SurclassementResponse surclasser(@PathVariable Long id,
                                            @RequestParam(defaultValue = "PANNE") MotifSurclassement motif) {
        return service.surclasser(id, motif);
    }

    @Operation(summary = "Lancer maintenant le contrôle automatique (sinon toutes les heures)",
            description = "Réaffecte les réservations des prochains jours dont le véhicule est en maintenance.")
    @PostMapping("/surclassement/controle")
    public Map<String, Integer> controler() {
        return Map.of("reservationsReaffectees", service.controlerVehiculesIndisponibles());
    }
}
