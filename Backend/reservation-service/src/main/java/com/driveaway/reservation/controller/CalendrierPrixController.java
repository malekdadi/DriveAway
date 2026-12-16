package com.driveaway.reservation.controller;

import com.driveaway.reservation.dto.CalendrierPrixResponse;
import com.driveaway.reservation.service.CalendrierPrixService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Calendrier des prix "dates flexibles". Sous /api/reservations/** pour passer par la route de la Gateway. */
@Tag(name = "Calendrier des prix", description = "Dates flexibles : prix, disponibilité et demande pour chaque date de départ")
@RestController
@RequestMapping("/api/reservations")
public class CalendrierPrixController {

    private final CalendrierPrixService service;

    public CalendrierPrixController(CalendrierPrixService service) {
        this.service = service;
    }

    /**
     * GET /api/reservations/calendrier-prix?vehiculeId=7&debutFenetre=2027-01-01&finFenetre=2027-01-31
     * &duree=5&prixJournalier=100&agenceRetrait=1&agenceRetour=2
     */
    @Operation(summary = "Calendrier des prix : toutes les dates de départ possibles pour une durée donnée")
    @GetMapping("/calendrier-prix")
    public CalendrierPrixResponse calendrier(
            @RequestParam Long vehiculeId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate debutFenetre,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate finFenetre,
            @RequestParam int duree,
            @RequestParam BigDecimal prixJournalier,
            @RequestParam Long agenceRetrait,
            @RequestParam(required = false) Long agenceRetour) {
        return service.calendrier(vehiculeId, debutFenetre, finFenetre, duree, prixJournalier,
                agenceRetrait, agenceRetour);
    }
}
