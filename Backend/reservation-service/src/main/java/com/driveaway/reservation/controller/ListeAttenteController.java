package com.driveaway.reservation.controller;

import com.driveaway.reservation.dto.ReservationRequest;
import com.driveaway.reservation.dto.attente.DemandeAttenteResponse;
import com.driveaway.reservation.dto.attente.PropositionsRequest;
import com.driveaway.reservation.dto.attente.TraitementAttenteResponse;
import com.driveaway.reservation.dto.attente.VehiculeSemblableResponse;
import com.driveaway.reservation.service.ListeAttenteService;
import com.driveaway.reservation.service.PropositionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Tag(name = "Liste d'attente",
        description = "File d'attente FIFO sur un véhicule déjà réservé, avec offre limitée dans le temps quand une place se libère")
@RestController
@RequestMapping("/api/reservations/attente")
public class ListeAttenteController {

    private final ListeAttenteService service;
    private final PropositionService propositionService;

    public ListeAttenteController(ListeAttenteService service, PropositionService propositionService) {
        this.service = service;
        this.propositionService = propositionService;
    }

    @Operation(summary = "S'inscrire en liste d'attente (après un 409 'déjà réservé')",
            description = "Même corps que POST /api/reservations. 409 si le véhicule est libre (réserver directement) "
                    + "ou si le client est déjà inscrit pour cette période.")
    @ApiResponse(responseCode = "201", description = "Client inscrit en liste d'attente")
    @ApiResponse(responseCode = "409", description = "Voiture libre (réserver directement) ou client déjà inscrit")
    @PostMapping
    public ResponseEntity<DemandeAttenteResponse> inscrire(@Valid @RequestBody ReservationRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.inscrire(req));
    }

    @Operation(summary = "Consulter une demande (statut, position dans la file, offre en cours)")
    @ApiResponse(responseCode = "200", description = "Demande trouvée")
    @ApiResponse(responseCode = "404", description = "Demande introuvable")
    @GetMapping("/{id}")
    public DemandeAttenteResponse consulter(@PathVariable Long id) {
        return service.consulter(id);
    }

    @Operation(summary = "Lister les demandes (filtres facultatifs : véhicule, client)")
    @GetMapping
    public List<DemandeAttenteResponse> rechercher(@RequestParam(required = false) Long vehiculeId,
                                                   @RequestParam(required = false) Long clientId) {
        return service.rechercher(vehiculeId, clientId);
    }

    @Operation(summary = "Accepter l'offre (crée la réservation)", description = "409 si pas d'offre en cours ou offre expirée.")
    @ApiResponse(responseCode = "200", description = "Offre acceptée, réservation créée")
    @ApiResponse(responseCode = "404", description = "Demande introuvable")
    @ApiResponse(responseCode = "409", description = "Aucune offre en cours, ou offre expirée")
    @PostMapping("/{id}/accepter")
    public DemandeAttenteResponse accepter(@PathVariable Long id) {
        return service.accepter(id);
    }

    @Operation(summary = "Refuser l'offre (elle passe au client suivant)")
    @ApiResponse(responseCode = "200", description = "Offre refusée")
    @ApiResponse(responseCode = "404", description = "Demande introuvable")
    @ApiResponse(responseCode = "409", description = "Aucune offre en cours")
    @PostMapping("/{id}/refuser")
    public DemandeAttenteResponse refuser(@PathVariable Long id) {
        return service.refuser(id);
    }

    @Operation(summary = "Chercher des voitures semblables libres aux dates de la demande (agence)",
            description = "Même catégorie d'abord, puis catégories supérieures. 503 si vehicule-service ne répond pas.")
    @ApiResponse(responseCode = "200", description = "Voitures semblables libres")
    @ApiResponse(responseCode = "404", description = "Demande introuvable")
    @ApiResponse(responseCode = "409", description = "La demande n'est plus en attente")
    @ApiResponse(responseCode = "503", description = "Le service véhicules ne répond pas")
    @GetMapping("/{id}/voitures-semblables")
    public List<VehiculeSemblableResponse> semblables(@PathVariable Long id) {
        return propositionService.semblables(id);
    }

    @Operation(summary = "Proposer 1 à 3 voitures semblables au client (agence)",
            description = "Les voitures sont bloquées pour lui pendant 2 h. 409 si des propositions attendent déjà une réponse.")
    @ApiResponse(responseCode = "201", description = "Voitures proposées au client")
    @ApiResponse(responseCode = "404", description = "Demande introuvable")
    @ApiResponse(responseCode = "409", description = "Propositions déjà en attente, ou voiture non disponible")
    @ApiResponse(responseCode = "503", description = "Le service véhicules ne répond pas")
    @PostMapping("/{id}/propositions")
    public ResponseEntity<DemandeAttenteResponse> proposer(@PathVariable Long id,
                                                           @Valid @RequestBody PropositionsRequest req) {
        propositionService.proposer(id, req);
        return ResponseEntity.status(HttpStatus.CREATED).body(service.consulter(id));
    }

    @Operation(summary = "Accepter une voiture proposée (crée la réservation au prix annoncé)")
    @ApiResponse(responseCode = "200", description = "Voiture acceptée, réservation créée")
    @ApiResponse(responseCode = "404", description = "Demande ou proposition introuvable")
    @ApiResponse(responseCode = "409", description = "La proposition n'est plus valable")
    @PostMapping("/{id}/propositions/{propositionId}/accepter")
    public DemandeAttenteResponse accepterProposition(@PathVariable Long id, @PathVariable Long propositionId) {
        propositionService.accepter(id, propositionId);
        return service.consulter(id);
    }

    @Operation(summary = "Refuser toutes les voitures proposées (le client garde sa place dans la file)")
    @ApiResponse(responseCode = "200", description = "Propositions refusées")
    @ApiResponse(responseCode = "404", description = "Demande introuvable")
    @ApiResponse(responseCode = "409", description = "Aucune proposition en cours")
    @PostMapping("/{id}/propositions/refuser")
    public DemandeAttenteResponse refuserPropositions(@PathVariable Long id) {
        propositionService.refuser(id);
        return service.consulter(id);
    }

    @Operation(summary = "Quitter la liste d'attente")
    @ApiResponse(responseCode = "200", description = "Demande annulée")
    @ApiResponse(responseCode = "404", description = "Demande introuvable")
    @ApiResponse(responseCode = "409", description = "Demande déjà terminée")
    @DeleteMapping("/{id}")
    public DemandeAttenteResponse annuler(@PathVariable Long id) {
        return service.annuler(id);
    }

    @Operation(summary = "Lancer maintenant le traitement planifié (sinon toutes les 5 minutes)",
            description = "Expire les offres sans réponse, périme les demandes passées et envoie les nouvelles offres.")
    @PostMapping("/traitement")
    public TraitementAttenteResponse traiter() {
        return service.traiter();
    }
}
