package com.driveaway.maintenance_service.controller;

import com.driveaway.maintenance_service.domain.Intervention;
import com.driveaway.maintenance_service.domain.StatutIntervention;
import com.driveaway.maintenance_service.domain.TypeIntervention;
import com.driveaway.maintenance_service.dto.*;
import com.driveaway.maintenance_service.service.InterventionService;
import com.driveaway.maintenance_service.service.MaintenanceService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/maintenance/interventions")
@Tag(name = "Maintenance & Interventions", description = "CRUD interventions + recherche + pagination")
public class InterventionController {

    private final InterventionService interventionService;
    private final MaintenanceService maintenanceService;

    public InterventionController(InterventionService interventionService,
                                  MaintenanceService maintenanceService) {
        this.interventionService = interventionService;
        this.maintenanceService = maintenanceService;
    }

    // ── POST /interventions ───────────────────────────────────────────────────

    @Operation(
            summary = "Créer une intervention",
            description = """
                    Crée une nouvelle intervention de maintenance.
                    
                    **Règles métier :**
                    - Si le statut est `PLANIFIEE` ou `EN_COURS` → immobilisation automatique + notification RabbitMQ `vehicule.immobilise`
                    - Si le véhicule est déjà immobilisé → **409 Conflict**
                    - Le coût total est calculé automatiquement depuis les pièces si non fourni
                    """
    )
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Intervention créée"),
            @ApiResponse(responseCode = "400", description = "Données invalides"),
            @ApiResponse(responseCode = "409", description = "Véhicule déjà immobilisé")
    })
    @PostMapping
    public ResponseEntity<Intervention> creer(
            @Valid @RequestBody
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    content = @Content(examples = @ExampleObject(value = """
                            {
                              "vehiculeId": 1,
                              "type": "VIDANGE",
                              "statut": "PLANIFIEE",
                              "kilometrage": 45000,
                              "garageNom": "Garage Express Charguia",
                              "pieces": [
                                { "reference": "FLT-HUILE-01", "designation": "Filtre à huile", "quantite": 1, "prixUnitaire": 35.0 },
                                { "reference": "HUI-MOT-5W40", "designation": "Huile moteur 5W40 (4L)", "quantite": 1, "prixUnitaire": 55.0 }
                              ]
                            }
                            """))) InterventionRequestDTO dto) {
        return ResponseEntity.status(HttpStatus.CREATED).body(interventionService.creerIntervention(dto));
    }

    // ── GET /interventions ────────────────────────────────────────────────────

    @Operation(summary = "Lister toutes les interventions")
    @ApiResponse(responseCode = "200", description = "Liste retournée")
    @GetMapping
    public ResponseEntity<List<Intervention>> listerToutes() {
        return ResponseEntity.ok(interventionService.listerToutes());
    }

    // ── GET /interventions/{id} ───────────────────────────────────────────────

    @Operation(summary = "Obtenir une intervention par ID")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Intervention trouvée"),
            @ApiResponse(responseCode = "404", description = "Intervention non trouvée")
    })
    @GetMapping("/{id}")
    public ResponseEntity<Intervention> parId(
            @Parameter(description = "ID de l'intervention", example = "1") @PathVariable Long id) {
        return ResponseEntity.ok(interventionService.trouverParId(id));
    }

    // ── GET /interventions/vehicule/{vehiculeId} ──────────────────────────────

    @Operation(summary = "Lister les interventions d'un véhicule")
    @GetMapping("/vehicule/{vehiculeId}")
    public ResponseEntity<List<Intervention>> parVehicule(
            @Parameter(description = "ID du véhicule", example = "1") @PathVariable Long vehiculeId) {
        return ResponseEntity.ok(interventionService.parVehicule(vehiculeId));
    }

    // ── GET /interventions/statut/{statut} ────────────────────────────────────

    @Operation(summary = "Filtrer par statut", description = "Valeurs : `PLANIFIEE`, `EN_COURS`, `TERMINEE`, `ANNULEE`")
    @GetMapping("/statut/{statut}")
    public ResponseEntity<List<Intervention>> parStatut(
            @Parameter(description = "Statut de l'intervention") @PathVariable StatutIntervention statut) {
        return ResponseEntity.ok(interventionService.parStatut(statut));
    }

    // ── GET /interventions/recherche ──────────────────────────────────────────

    @Operation(
            summary = "Recherche multi-critères paginée",
            description = "Tous les paramètres sont optionnels. Par défaut : page=0, size=10, tri par dateIntervention desc."
    )
    @GetMapping("/recherche")
    public ResponseEntity<Page<Intervention>> rechercher(
            @Parameter(description = "ID du véhicule (optionnel)") @RequestParam(required = false) Long vehiculeId,
            @Parameter(description = "Statut (optionnel)") @RequestParam(required = false) StatutIntervention statut,
            @Parameter(description = "Type (optionnel)") @RequestParam(required = false) TypeIntervention type,
            @Parameter(description = "Numéro de page (0-based)", example = "0") @RequestParam(defaultValue = "0") int page,
            @Parameter(description = "Taille de page", example = "10") @RequestParam(defaultValue = "10") int size) {
        PageRequest pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "dateIntervention"));
        return ResponseEntity.ok(interventionService.rechercherMultiCriteres(vehiculeId, statut, type, pageable));
    }

    // ── PATCH /interventions/{id} ─────────────────────────────────────────────

    @Operation(
            summary = "Mettre à jour une intervention",
            description = """
                    Met à jour les champs fournis (patch partiel).
                    
                    **Règles métier :**
                    - Passage à `TERMINEE` ou `ANNULEE` → levée automatique de l'immobilisation active + notification RabbitMQ `notification.user`
                    """
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Intervention mise à jour"),
            @ApiResponse(responseCode = "404", description = "Intervention non trouvée")
    })
    @PatchMapping("/{id}")
    public ResponseEntity<Intervention> mettreAJour(
            @Parameter(description = "ID de l'intervention", example = "1") @PathVariable Long id,
            @RequestBody InterventionRequestDTO dto) {
        return ResponseEntity.ok(interventionService.mettreAJour(id, dto));
    }

    // ── DELETE /interventions/{id} ────────────────────────────────────────────

    @Operation(summary = "Supprimer une intervention")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Supprimée"),
            @ApiResponse(responseCode = "404", description = "Non trouvée")
    })
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> supprimer(
            @Parameter(description = "ID de l'intervention", example = "1") @PathVariable Long id) {
        interventionService.supprimer(id);
        return ResponseEntity.noContent().build();
    }

    // ── GET /interventions/dashboard ──────────────────────────────────────────

    @Operation(summary = "Dashboard global de maintenance",
               description = "Compteurs agrégés : total, planifiées, en cours, terminées, coût global, véhicules immobilisés.")
    @GetMapping("/dashboard")
    public ResponseEntity<MaintenanceDashboardDTO> dashboard() {
        return ResponseEntity.ok(maintenanceService.getDashboard());
    }

    // ── GET /interventions/tco/{vehiculeId} ───────────────────────────────────

    @Operation(
            summary = "Calculer le TCO (Total Cost of Ownership) d'un véhicule",
            description = "Somme tous les coûts d'intervention. Si ≥ 3000 DT → alerte réforme."
    )
    @GetMapping("/tco/{vehiculeId}")
    public ResponseEntity<TcoVehiculeDTO> tco(
            @Parameter(description = "ID du véhicule", example = "1") @PathVariable Long vehiculeId) {
        return ResponseEntity.ok(maintenanceService.calculerTco(vehiculeId));
    }

    // ── GET /interventions/garages-proches ────────────────────────────────────

    @Operation(summary = "Lister les garages proches", description = "Retourne une liste statique de garages partenaires avec distance et durée estimée.")
    @GetMapping("/garages-proches")
    public ResponseEntity<List<GarageDistanceDTO>> garagesProches() {
        return ResponseEntity.ok(maintenanceService.getGaragesProches());
    }
}
