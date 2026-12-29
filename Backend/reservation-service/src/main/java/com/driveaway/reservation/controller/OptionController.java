package com.driveaway.reservation.controller;

import com.driveaway.reservation.dto.options.*;
import com.driveaway.reservation.service.OptionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@Tag(name = "Options et équipements",
        description = "GPS, siège bébé, conducteur supplémentaire, assurance : prix par jour, stock par agence, règles de validation")
@RestController
@RequestMapping("/api/reservations")
public class OptionController {

    private final OptionService service;

    public OptionController(OptionService service) {
        this.service = service;
    }

    // ---------- Catalogue et stock ----------

    @Operation(summary = "Catalogue des options (prix par jour, plafond, quantité max, stock limité ou non)")
    @GetMapping("/options/catalogue")
    public List<OptionCatalogueResponse> catalogue() {
        return service.catalogue();
    }

    @Operation(summary = "Créer ou modifier une option du catalogue",
            description = "Les réservations existantes gardent le prix du moment où l'option a été choisie.")
    @PutMapping("/options/catalogue/{code}")
    public OptionCatalogueResponse enregistrerOption(@PathVariable String code,
                                                     @Valid @RequestBody OptionCatalogueRequest req) {
        return service.enregistrerOption(code, req);
    }

    @Operation(summary = "Définir le stock d'un équipement dans une agence (ex. 3 sièges bébé à l'agence 1)",
            description = "Sans stock saisi, un équipement à stock limité n'est pas disponible dans l'agence.")
    @ApiResponse(responseCode = "200", description = "Stock enregistré")
    @ApiResponse(responseCode = "404", description = "Option inconnue")
    @ApiResponse(responseCode = "409", description = "Cette option n'a pas de stock limité")
    @PutMapping("/options/stock/{agenceId}/{code}")
    public StockResponse definirStock(@PathVariable Long agenceId, @PathVariable String code,
                                      @Valid @RequestBody StockRequest req) {
        return service.definirStock(agenceId, code, req.quantite());
    }

    @Operation(summary = "Options encore disponibles dans une agence sur une période",
            description = "restant = stock − réservés le jour le plus chargé de la période.")
    @GetMapping("/options/disponibilite")
    public List<DisponibiliteOptionResponse> disponibilite(
            @RequestParam Long agenceId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateDebut,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateFin) {
        return service.disponibilite(agenceId, dateDebut, dateFin);
    }

    // ---------- Options d'une réservation ----------

    @Operation(summary = "Options d'une réservation, avec le détail des prix")
    @ApiResponse(responseCode = "200", description = "Options de la réservation")
    @ApiResponse(responseCode = "404", description = "Réservation introuvable")
    @GetMapping("/{id}/options")
    public OptionsReservationResponse consulter(@PathVariable Long id) {
        return service.consulter(id);
    }

    @Operation(summary = "Choisir les options d'une réservation (remplace la liste précédente)",
            description = "400 : quantité trop grande, conducteur de moins de 21 ans, option en double. "
                    + "409 : stock épuisé dans l'agence, assurance tous risques manquante pour un SUV, "
                    + "réservation annulée/terminée ou contrat signé. montant_estime est mis à jour.")
    @ApiResponse(responseCode = "200", description = "Options enregistrées, montant recalculé")
    @ApiResponse(responseCode = "404", description = "Réservation ou option introuvable")
    @ApiResponse(responseCode = "409", description = "Stock épuisé, assurance obligatoire manquante ou contrat signé")
    @PutMapping("/{id}/options")
    public OptionsReservationResponse choisir(@PathVariable Long id, @Valid @RequestBody OptionsReservationRequest req) {
        return service.choisir(id, req);
    }
}
