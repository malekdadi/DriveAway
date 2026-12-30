package com.driveaway.maintenance_service.controller;

import com.driveaway.maintenance_service.domain.Immobilisation;
import com.driveaway.maintenance_service.domain.StatutImmobilisation;
import com.driveaway.maintenance_service.service.ImmobilisationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/maintenance/immobilisations")
@Tag(name = "Immobilisations", description = "Gestion des immobilisations + RabbitMQ")
public class ImmobilisationController {

    private final ImmobilisationService immobilisationService;

    public ImmobilisationController(ImmobilisationService immobilisationService) {
        this.immobilisationService = immobilisationService;
    }

    // ── POST /immobilisations ─────────────────────────────────────────────────

    @Operation(
            summary = "Créer une immobilisation manuelle",
            description = """
                    Immobilise manuellement un véhicule (hors intervention).
                    
                    **Règles métier :**
                    - Véhicule déjà immobilisé → **409 Conflict**
                    - Envoie un message sur la queue RabbitMQ `vehicule.immobilise`
                    """
    )
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Immobilisation créée"),
            @ApiResponse(responseCode = "409", description = "Véhicule déjà immobilisé")
    })
    @PostMapping
    public ResponseEntity<Immobilisation> creer(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    content = @Content(examples = @ExampleObject(value = """
                            {
                              "vehiculeId": 1,
                              "motif": "Panne moteur",
                              "dateFinPrevue": "2026-12-10T18:00:00"
                            }
                            """)))
            @RequestBody Map<String, Object> body) {
        if (body == null || body.get("vehiculeId") == null) {
            throw new IllegalArgumentException("L'identifiant du véhicule est obligatoire");
        }
        Long vehiculeId;
        try {
            vehiculeId = Long.valueOf(body.get("vehiculeId").toString().trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("L'identifiant du véhicule doit être un entier positif");
        }
        if (vehiculeId <= 0) {
            throw new IllegalArgumentException("L'identifiant du véhicule doit être positif");
        }
        String motif = body.get("motif") != null ? body.get("motif").toString().trim() : "";
        if (motif.length() < 3 || !motif.matches(".*[\\p{L}].*")) {
            throw new IllegalArgumentException("Le motif d'immobilisation est obligatoire (au moins 3 caractères et une lettre)");
        }
        Object rawEnd = body.get("dateFinPrevue");
        LocalDateTime dateFinPrevue = null;
        if (rawEnd != null && !rawEnd.toString().isBlank()) {
            dateFinPrevue = LocalDateTime.parse(rawEnd.toString().trim());
        }
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(immobilisationService.creer(vehiculeId, motif, dateFinPrevue));
    }

    // ── GET /immobilisations ──────────────────────────────────────────────────

    @Operation(summary = "Lister toutes les immobilisations")
    @ApiResponse(responseCode = "200", description = "Liste retournée")
    @GetMapping
    public ResponseEntity<List<Immobilisation>> listerToutes() {
        return ResponseEntity.ok(immobilisationService.listerToutes());
    }

    // ── GET /immobilisations/{id} ─────────────────────────────────────────────

    @Operation(summary = "Obtenir une immobilisation par ID")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Trouvée"),
            @ApiResponse(responseCode = "404", description = "Non trouvée")
    })
    @GetMapping("/{id}")
    public ResponseEntity<Immobilisation> parId(
            @Parameter(description = "ID de l'immobilisation", example = "1") @PathVariable Long id) {
        return ResponseEntity.ok(immobilisationService.trouverParId(id));
    }

    // ── GET /immobilisations/vehicule/{vehiculeId} ────────────────────────────

    @Operation(summary = "Lister les immobilisations d'un véhicule")
    @GetMapping("/vehicule/{vehiculeId}")
    public ResponseEntity<List<Immobilisation>> parVehicule(
            @Parameter(description = "ID du véhicule", example = "1") @PathVariable Long vehiculeId) {
        return ResponseEntity.ok(immobilisationService.parVehicule(vehiculeId));
    }

    // ── GET /immobilisations/statut/{statut} ──────────────────────────────────

    @Operation(summary = "Filtrer par statut", description = "Valeurs : `ACTIVE`, `LEVEE`")
    @GetMapping("/statut/{statut}")
    public ResponseEntity<List<Immobilisation>> parStatut(
            @Parameter(description = "Statut de l'immobilisation") @PathVariable StatutImmobilisation statut) {
        return ResponseEntity.ok(immobilisationService.parStatut(statut));
    }

    // ── PATCH /immobilisations/{id}/lever ─────────────────────────────────────

    @Operation(
            summary = "Lever une immobilisation",
            description = """
                    Passe le statut à `LEVEE` et envoie une notification sur la queue RabbitMQ `notification.user`.
                    
                    **Règle :** Impossible de lever une immobilisation déjà levée → **409 Conflict**
                    """
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Immobilisation levée"),
            @ApiResponse(responseCode = "404", description = "Non trouvée"),
            @ApiResponse(responseCode = "409", description = "Déjà levée")
    })
    @PatchMapping("/{id}/lever")
    public ResponseEntity<Immobilisation> lever(
            @Parameter(description = "ID de l'immobilisation à lever", example = "1") @PathVariable Long id) {
        return ResponseEntity.ok(immobilisationService.lever(id));
    }

    // ── DELETE /immobilisations/{id} ──────────────────────────────────────────

    @Operation(summary = "Supprimer une immobilisation")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Supprimée"),
            @ApiResponse(responseCode = "404", description = "Non trouvée")
    })
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> supprimer(
            @Parameter(description = "ID de l'immobilisation", example = "1") @PathVariable Long id) {
        immobilisationService.supprimer(id);
        return ResponseEntity.noContent().build();
    }
}
