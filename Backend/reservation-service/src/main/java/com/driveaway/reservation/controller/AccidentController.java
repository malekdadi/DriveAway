package com.driveaway.reservation.controller;

import com.driveaway.reservation.dto.accident.DeclarationAccidentRequest;
import com.driveaway.reservation.dto.accident.DossierAccidentResponse;
import com.driveaway.reservation.dto.accident.FicheAccidentResponse;
import com.driveaway.reservation.dto.accident.RecitRequest;
import com.driveaway.reservation.model.StatutAccident;
import com.driveaway.reservation.service.AccidentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Tag(name = "Déclaration d'accident (IA gratuite)",
        description = "Le client raconte, l'IA gratuite (Gemini) remplit la fiche, il la vérifie et l'envoie.")
@RestController
@RequestMapping("/api/reservations")
public class AccidentController {

    private final AccidentService service;

    public AccidentController(AccidentService service) {
        this.service = service;
    }

    @Operation(summary = "Étape 1 : pré-remplir la fiche à partir du récit",
            description = "Rien n'est enregistré. questions : ce qui manque dans le récit. alerte : date hors de la "
                    + "location. IA arrêtée : iaDisponible=false, fiche à compléter à la main. "
                    + "409 : la voiture n'est pas chez le client.")
    @ApiResponse(responseCode = "200", description = "Fiche proposée, à vérifier")
    @ApiResponse(responseCode = "404", description = "Pas de contrat pour cette réservation")
    @ApiResponse(responseCode = "409", description = "La voiture n'est pas chez le client")
    @PostMapping("/{id}/accidents/analyse")
    public FicheAccidentResponse analyser(@PathVariable Long id, @Valid @RequestBody RecitRequest req) {
        return service.analyser(id, req.recit());
    }

    @Operation(summary = "Étape 2 : envoyer la fiche vérifiée et ouvrir le dossier",
            description = "Voiture qui ne roule plus : elle passe EN_MAINTENANCE. 400 : date hors de la location. "
                    + "409 : accident déjà déclaré ce jour-là, ou voiture pas chez le client.")
    @ApiResponse(responseCode = "201", description = "Dossier ouvert")
    @ApiResponse(responseCode = "404", description = "Pas de contrat pour cette réservation")
    @ApiResponse(responseCode = "409", description = "Accident déjà déclaré ce jour-là, ou voiture pas chez le client")
    @PostMapping("/{id}/accidents")
    @ResponseStatus(HttpStatus.CREATED)
    public DossierAccidentResponse declarer(@PathVariable Long id, @Valid @RequestBody DeclarationAccidentRequest req) {
        return service.declarer(id, req);
    }

    @Operation(summary = "Accidents déclarés pour une réservation")
    @GetMapping("/{id}/accidents")
    public List<DossierAccidentResponse> parReservation(@PathVariable Long id) {
        return service.parReservation(id);
    }

    @Operation(summary = "Agence : dossiers à traiter, blessés d'abord")
    @GetMapping("/accidents")
    public List<DossierAccidentResponse> lister(@RequestParam(defaultValue = "OUVERT") StatutAccident statut) {
        return service.lister(statut);
    }

    @Operation(summary = "Agence : clôturer après le retour et le contrôle de la voiture",
            description = "La voiture redevient DISPONIBLE. 409 : voiture pas encore rendue, ou dossier déjà clos.")
    @ApiResponse(responseCode = "200", description = "Dossier clos")
    @ApiResponse(responseCode = "404", description = "Dossier introuvable")
    @ApiResponse(responseCode = "409", description = "Voiture pas encore rendue, ou dossier déjà clos")
    @PatchMapping("/accidents/{dossierId}/cloture")
    public DossierAccidentResponse cloturer(@PathVariable Long dossierId) {
        return service.cloturer(dossierId);
    }
}
