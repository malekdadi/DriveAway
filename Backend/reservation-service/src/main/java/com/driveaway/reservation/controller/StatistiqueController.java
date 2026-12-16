package com.driveaway.reservation.controller;

import com.driveaway.reservation.dto.statistiques.AnnulationsResponse;
import com.driveaway.reservation.dto.statistiques.ChiffreAffairesMensuelResponse;
import com.driveaway.reservation.dto.statistiques.DureeLocationResponse;
import com.driveaway.reservation.dto.statistiques.OccupationResponse;
import com.driveaway.reservation.dto.statistiques.ResumeStatistiquesResponse;
import com.driveaway.reservation.dto.statistiques.VehiculesRentablesResponse;
import com.driveaway.reservation.service.StatistiqueService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

/**
 * Tableau de bord. Les endpoints vivent sous /api/reservations/** pour passer par la route de la Gateway.
 * Toutes les dates sont au format AAAA-MM-JJ, bornes incluses.
 */
@Tag(name = "Statistiques", description = "Indicateurs du tableau de bord (occupation, rentabilité, annulations, CA)")
@RestController
@RequestMapping("/api/reservations/statistiques")
public class StatistiqueController {

    private final StatistiqueService service;

    public StatistiqueController(StatistiqueService service) {
        this.service = service;
    }

    /** GET /api/reservations/statistiques/resume?debut=2026-12-01&fin=2026-12-31 */
    @Operation(summary = "Résumé : tous les indicateurs de la période en un appel")
    @GetMapping("/resume")
    public ResumeStatistiquesResponse resume(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate debut,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fin) {
        return service.resume(debut, fin);
    }

    @Operation(summary = "Taux d'occupation par véhicule et par agence")
    @GetMapping("/occupation")
    public OccupationResponse occupation(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate debut,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fin) {
        return service.occupation(debut, fin);
    }

    @Operation(summary = "Véhicules les plus rentables (top N)")
    @GetMapping("/vehicules-rentables")
    public VehiculesRentablesResponse vehiculesRentables(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate debut,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fin,
            @RequestParam(defaultValue = "5") int limite) {
        return service.vehiculesRentables(debut, fin, limite);
    }

    @Operation(summary = "Durée moyenne des locations et ponctualité des retours")
    @GetMapping("/duree-moyenne")
    public DureeLocationResponse dureeMoyenne(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate debut,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fin) {
        return service.dureeLocations(debut, fin);
    }

    @Operation(summary = "Taux d'annulation et détail par motif")
    @GetMapping("/annulations")
    public AnnulationsResponse annulations(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate debut,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fin) {
        return service.annulations(debut, fin);
    }

    /** GET /api/reservations/statistiques/chiffre-affaires-mensuel?annee=2026 */
    @Operation(summary = "Chiffre d'affaires mois par mois sur une année")
    @GetMapping("/chiffre-affaires-mensuel")
    public ChiffreAffairesMensuelResponse chiffreAffairesMensuel(@RequestParam int annee) {
        return service.chiffreAffairesMensuel(annee);
    }
}
