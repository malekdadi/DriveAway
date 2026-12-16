package com.driveaway.reservation.controller;

import com.driveaway.reservation.dto.ReservationRequest;
import com.driveaway.reservation.dto.attente.DemandeAttenteResponse;
import com.driveaway.reservation.dto.attente.TraitementAttenteResponse;
import com.driveaway.reservation.service.ListeAttenteService;
import io.swagger.v3.oas.annotations.Operation;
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

    public ListeAttenteController(ListeAttenteService service) {
        this.service = service;
    }

    @Operation(summary = "S'inscrire en liste d'attente (après un 409 'déjà réservé')",
            description = "Même corps que POST /api/reservations. 409 si le véhicule est libre (réserver directement) "
                    + "ou si le client est déjà inscrit pour cette période.")
    @PostMapping
    public ResponseEntity<DemandeAttenteResponse> inscrire(@Valid @RequestBody ReservationRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.inscrire(req));
    }

    @Operation(summary = "Consulter une demande (statut, position dans la file, offre en cours)")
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
    @PostMapping("/{id}/accepter")
    public DemandeAttenteResponse accepter(@PathVariable Long id) {
        return service.accepter(id);
    }

    @Operation(summary = "Refuser l'offre (elle passe au client suivant)")
    @PostMapping("/{id}/refuser")
    public DemandeAttenteResponse refuser(@PathVariable Long id) {
        return service.refuser(id);
    }

    @Operation(summary = "Quitter la liste d'attente")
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
