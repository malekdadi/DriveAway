package com.driveaway.reservation.controller;

import com.driveaway.reservation.dto.flotte.EtatFlotteResponse;
import com.driveaway.reservation.dto.flotte.TarifAllerSimpleResponse;
import com.driveaway.reservation.dto.flotte.TransfertObligatoire;
import com.driveaway.reservation.service.FlotteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Rééquilibrage de la flotte. Sous /api/reservations/** pour passer par la route de la Gateway. */
@Tag(name = "Flotte", description = "Rééquilibrage des véhicules entre agences et frais d'aller simple")
@RestController
@RequestMapping("/api/reservations/flotte")
public class FlotteController {

    private final FlotteService service;

    public FlotteController(FlotteService service) {
        this.service = service;
    }

    /** GET /api/reservations/flotte/agences?date=2026-12-20&horizon=14 */
    @Operation(summary = "Bilan des agences (DEFICIT / EQUILIBRE / EXCEDENT) et transferts conseillés")
    @GetMapping("/agences")
    public EtatFlotteResponse agences(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) Integer horizon) {
        return service.etat(date != null ? date : LocalDate.now(), horizon);
    }

    /** GET /api/reservations/flotte/transferts?horizon=14 */
    @Operation(summary = "Véhicules à déplacer d'une agence à une autre avant leur prochaine location")
    @GetMapping("/transferts")
    public List<TransfertObligatoire> transferts(@RequestParam(required = false) Integer horizon) {
        return service.transfertsObligatoires(horizon);
    }

    /** GET /api/reservations/flotte/aller-simple/tarif?agenceRetrait=1&agenceRetour=2&dateDebut=...&dateFin=...&prixJournalier=100 */
    @Operation(summary = "Devis des frais d'aller simple (selon la situation de l'agence de retour)")
    @GetMapping("/aller-simple/tarif")
    public TarifAllerSimpleResponse tarifAllerSimple(
            @RequestParam Long agenceRetrait,
            @RequestParam Long agenceRetour,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateDebut,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateFin,
            @RequestParam BigDecimal prixJournalier) {
        return service.devisAllerSimple(agenceRetrait, agenceRetour, dateDebut, dateFin, prixJournalier);
    }
}
