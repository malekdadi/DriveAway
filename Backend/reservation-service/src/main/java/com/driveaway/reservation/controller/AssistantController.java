package com.driveaway.reservation.controller;

import com.driveaway.reservation.assistant.AssistantService;
import com.driveaway.reservation.dto.ReservationResponse;
import com.driveaway.reservation.dto.assistant.AssistantRequest;
import com.driveaway.reservation.dto.assistant.AssistantResponse;
import com.driveaway.reservation.dto.assistant.ConfirmationRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@Tag(name = "Assistant de réservation (IA)",
        description = "Le client écrit sa demande en langage naturel ; l'IA Claude utilise les services existants "
                + "(véhicules, agences, calendrier des prix, disponibilité) comme des outils et prépare une "
                + "proposition. La réservation n'est créée qu'à la confirmation du client.")
@RestController
@RequestMapping("/api/reservations/assistant")
public class AssistantController {

    private final AssistantService service;

    public AssistantController(AssistantService service) {
        this.service = service;
    }

    @Operation(summary = "Écrire à l'assistant",
            description = "Sans conversationId : nouvelle conversation (l'identifiant est renvoyé ; le remettre dans "
                    + "les messages suivants). Exemple : « Je veux un SUV du 10 au 15 août à Tunis, pas plus de "
                    + "400 DT ». outilsUtilises montre ce que l'assistant a consulté. "
                    + "503 : IA indisponible (utiliser la réservation classique).")
    @ApiResponse(responseCode = "200", description = "Réponse de l'assistant")
    @ApiResponse(responseCode = "503", description = "Assistant indisponible")
    @PostMapping("/messages")
    public AssistantResponse message(@Valid @RequestBody AssistantRequest req) {
        return service.discuter(req);
    }

    @Operation(summary = "Confirmer la réservation proposée par l'assistant",
            description = "Crée la réservation avec toutes les règles habituelles (disponibilité revérifiée, prix "
                    + "recalculé). 409 : pas de proposition, ou véhicule pris entre-temps.")
    @ApiResponse(responseCode = "201", description = "Réservation créée")
    @ApiResponse(responseCode = "409", description = "Pas de proposition, ou voiture prise entre-temps")
    @PostMapping("/conversations/{conversationId}/confirmation")
    @ResponseStatus(HttpStatus.CREATED)
    public ReservationResponse confirmer(@PathVariable String conversationId,
                                         @Valid @RequestBody ConfirmationRequest req) {
        return service.confirmer(conversationId, req.clientId());
    }
}
