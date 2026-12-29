package com.driveaway.reservation.controller;

import com.driveaway.reservation.dto.objet.DescriptionObjetRequest;
import com.driveaway.reservation.dto.objet.FicheObjetResponse;
import com.driveaway.reservation.dto.objet.ObjetPerduRequest;
import com.driveaway.reservation.dto.objet.ObjetPerduResponse;
import com.driveaway.reservation.dto.objet.ObjetTrouveRequest;
import com.driveaway.reservation.dto.objet.ObjetTrouveResponse;
import com.driveaway.reservation.service.ObjetService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Tag(name = "Objets oubliés (IA gratuite)",
        description = "Le client décrit son objet, l'agence note les objets trouvés, le service compare les deux.")
@RestController
@RequestMapping("/api/reservations")
public class ObjetController {

    private final ObjetService service;

    public ObjetController(ObjetService service) {
        this.service = service;
    }

    @Operation(summary = "Proposer le type et la couleur d'après la description",
            description = "Pour le client et pour l'agence. Rien n'est enregistré. categorie null : IA arrêtée.")
    @PostMapping("/objets/analyse")
    public FicheObjetResponse analyser(@Valid @RequestBody DescriptionObjetRequest req) {
        return service.analyser(req.description());
    }

    @Operation(summary = "Client : déclarer un objet oublié",
            description = "statut PROPOSE : un objet ressemblant est déjà à l'agence. 409 : voiture pas encore prise.")
    @ApiResponse(responseCode = "201", description = "Objet déclaré")
    @ApiResponse(responseCode = "404", description = "Pas de contrat pour cette réservation")
    @ApiResponse(responseCode = "409", description = "Voiture pas encore prise, ou objet déjà déclaré")
    @PostMapping("/{id}/objets-perdus")
    @ResponseStatus(HttpStatus.CREATED)
    public ObjetPerduResponse declarer(@PathVariable Long id, @Valid @RequestBody ObjetPerduRequest req) {
        return service.declarer(id, req);
    }

    @Operation(summary = "Objets déclarés pour une réservation")
    @GetMapping("/{id}/objets-perdus")
    public List<ObjetPerduResponse> parReservation(@PathVariable Long id) {
        return service.parReservation(id);
    }

    @Operation(summary = "Agence : objets que les clients cherchent encore")
    @GetMapping("/objets-perdus")
    public List<ObjetPerduResponse> recherches() {
        return service.recherches();
    }

    @Operation(summary = "Agence : noter un objet trouvé dans une voiture",
            description = "correspondances : clients qui cherchent un objet ressemblant, ils sont prévenus.")
    @ApiResponse(responseCode = "201", description = "Objet enregistré, avec les clients possibles")
    @ApiResponse(responseCode = "404", description = "Voiture introuvable")
    @ApiResponse(responseCode = "503", description = "Le service véhicules ne répond pas")
    @PostMapping("/objets-trouves")
    @ResponseStatus(HttpStatus.CREATED)
    public ObjetTrouveResponse noter(@Valid @RequestBody ObjetTrouveRequest req) {
        return service.noter(req);
    }

    @Operation(summary = "Agence : objets trouvés, avec les clients possibles")
    @GetMapping("/objets-trouves")
    public List<ObjetTrouveResponse> trouves() {
        return service.trouves();
    }

    @Operation(summary = "Agence : l'objet est remis au client")
    @ApiResponse(responseCode = "200", description = "Objet rendu au client")
    @ApiResponse(responseCode = "404", description = "Objet ou déclaration introuvable")
    @ApiResponse(responseCode = "409", description = "Objet déjà rendu, ou qui ne correspond pas")
    @PatchMapping("/objets-trouves/{trouveId}/remise")
    public ObjetTrouveResponse remettre(@PathVariable Long trouveId, @RequestParam Long objetPerduId) {
        return service.remettre(trouveId, objetPerduId);
    }

    @Operation(summary = "Agence : ce n'est pas l'objet de ce client")
    @ApiResponse(responseCode = "200", description = "Correspondance écartée")
    @ApiResponse(responseCode = "404", description = "Objet ou déclaration introuvable")
    @ApiResponse(responseCode = "409", description = "Objet déjà rendu, ou qui ne correspond pas")
    @PatchMapping("/objets-trouves/{trouveId}/refus")
    public ObjetTrouveResponse ecarter(@PathVariable Long trouveId, @RequestParam Long objetPerduId) {
        return service.ecarter(trouveId, objetPerduId);
    }

    @Operation(summary = "Agence : supprimer un objet noté par erreur (409 s'il est rendu)")
    @ApiResponse(responseCode = "204", description = "Objet supprimé")
    @ApiResponse(responseCode = "404", description = "Objet introuvable")
    @ApiResponse(responseCode = "409", description = "Objet déjà rendu")
    @DeleteMapping("/objets-trouves/{trouveId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void supprimer(@PathVariable Long trouveId) {
        service.supprimer(trouveId);
    }
}
