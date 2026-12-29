package com.driveaway.reservation.controller;

import com.driveaway.reservation.dto.ProlongationRequest;
import com.driveaway.reservation.dto.ReservationConflitResponse;
import com.driveaway.reservation.dto.ReservationRequest;
import com.driveaway.reservation.dto.ReservationResponse;
import com.driveaway.reservation.dto.recommandation.RecommandationRequest;
import com.driveaway.reservation.dto.recommandation.RecommandationTopResponse;
import com.driveaway.reservation.model.StatutReservation;
import com.driveaway.reservation.service.RecommandationService;
import com.driveaway.reservation.service.ReservationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@Tag(name = "Réservations", description = "Création, recherche et cycle de vie des réservations")
@RestController
@RequestMapping("/api/reservations")
public class ReservationController {

    private final ReservationService service;
    private final RecommandationService recommandationService;

    public ReservationController(ReservationService service, RecommandationService recommandationService) {
        this.service = service;
        this.recommandationService = recommandationService;
    }

    @Operation(summary = "Créer une réservation (statut EN_ATTENTE)")
    @ApiResponse(responseCode = "201", description = "Réservation créée")
    @ApiResponse(responseCode = "404", description = "Voiture, client ou agence introuvable")
    @ApiResponse(responseCode = "409", description = "Voiture déjà réservée sur cette période")
    @PostMapping
    public ResponseEntity<ReservationResponse> creer(@Valid @RequestBody ReservationRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.creer(req));
    }

    @Operation(summary = "Consulter une réservation")
    @ApiResponse(responseCode = "200", description = "Réservation trouvée")
    @ApiResponse(responseCode = "404", description = "Réservation introuvable")
    @GetMapping("/{id}")
    public ReservationResponse consulter(@PathVariable Long id) {
        return service.consulter(id);
    }

    /**
     * Historique des réservations d'un client : GET /api/reservations?clientId=1
     * (peut aussi être filtré par statut, dates, véhicule ; résultat paginé).
     */
    @Operation(summary = "Rechercher / historique des réservations (filtres facultatifs, paginé)")
    @GetMapping
    public Page<ReservationResponse> rechercher(
            @RequestParam(required = false) Long clientId,
            @RequestParam(required = false) Long vehiculeId,
            @RequestParam(required = false) StatutReservation statut,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateDebut,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateFin,
            @ParameterObject @PageableDefault(size = 10, sort = "dateReservation") Pageable pageable) {
        return service.rechercher(clientId, vehiculeId, statut, dateDebut, dateFin, pageable);
    }

    /** Réservations en cours d'un client (EN_ATTENTE et CONFIRMEE). */
    @Operation(summary = "Réservations en cours d'un client")
    @GetMapping("/client/{clientId}/en-cours")
    public List<ReservationResponse> enCours(@PathVariable Long clientId) {
        return service.reservationsEnCours(clientId);
    }

    @Operation(summary = "Vérifier la disponibilité d'un véhicule")
    @GetMapping("/disponibilite")
    public Map<String, Object> disponibilite(
            @RequestParam Long vehiculeId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateDebut,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateFin) {
        return Map.of("vehiculeId", vehiculeId, "disponible", service.estDisponible(vehiculeId, dateDebut, dateFin));
    }

    /** Utilisé par maintenance-service (OpenFeign) avant de mettre un véhicule en maintenance. */
    @Operation(summary = "Le véhicule a-t-il une réservation active à partir d'aujourd'hui ?")
    @GetMapping("/conflits")
    public ReservationConflitResponse conflits(@RequestParam("vehiculeId") Long vehiculeId) {
        return service.conflits(vehiculeId);
    }

    @Operation(summary = "Modifier une réservation")
    @ApiResponse(responseCode = "200", description = "Réservation modifiée")
    @ApiResponse(responseCode = "404", description = "Réservation introuvable")
    @ApiResponse(responseCode = "409", description = "Contrat déjà signé, réservation terminée ou voiture déjà réservée")
    @PutMapping("/{id}")
    public ReservationResponse modifier(@PathVariable Long id, @Valid @RequestBody ReservationRequest req) {
        return service.modifier(id, req);
    }

    @Operation(summary = "Prolonger une réservation")
    @ApiResponse(responseCode = "200", description = "Réservation prolongée")
    @ApiResponse(responseCode = "404", description = "Réservation introuvable")
    @ApiResponse(responseCode = "409", description = "Voiture déjà réservée ensuite, ou réservation terminée ou annulée")
    @PatchMapping("/{id}/prolongation")
    public ReservationResponse prolonger(@PathVariable Long id, @Valid @RequestBody ProlongationRequest req) {
        return service.prolonger(id, req);
    }

    @Operation(summary = "Confirmer une réservation EN_ATTENTE")
    @ApiResponse(responseCode = "200", description = "Réservation confirmée")
    @ApiResponse(responseCode = "404", description = "Réservation introuvable")
    @ApiResponse(responseCode = "409", description = "La réservation n'est pas EN_ATTENTE")
    @PatchMapping("/{id}/confirmation")
    public ReservationResponse confirmer(@PathVariable Long id) {
        return service.confirmer(id);
    }

    @Operation(summary = "Annuler une réservation")
    @ApiResponse(responseCode = "200", description = "Réservation annulée, avec les frais éventuels")
    @ApiResponse(responseCode = "404", description = "Réservation introuvable")
    @ApiResponse(responseCode = "409", description = "Voiture déjà partie, ou réservation déjà annulée, refusée ou terminée")
    @PatchMapping("/{id}/annulation")
    public ReservationResponse annuler(@PathVariable Long id) {
        return service.annuler(id);
    }

    @Operation(summary = "Recommander le Top 3 de véhicules pour un client authentifié (Gemini 2.5 Flash)")
    @ApiResponse(responseCode = "200", description = "Top 3 personnalisé généré")
    @PostMapping("/recommandations")
    public RecommandationTopResponse recommanderTop3(@RequestBody(required = false) RecommandationRequest req) {
        return recommandationService.recommanderTop3(req);
    }

    @Operation(summary = "Supprimer une réservation")
    @ApiResponse(responseCode = "204", description = "Réservation supprimée")
    @ApiResponse(responseCode = "404", description = "Réservation introuvable")
    @ApiResponse(responseCode = "409", description = "Un contrat est lié, ou la réservation est confirmée")
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> supprimer(@PathVariable Long id) {
        service.supprimer(id);
        return ResponseEntity.noContent().build();
    }
}