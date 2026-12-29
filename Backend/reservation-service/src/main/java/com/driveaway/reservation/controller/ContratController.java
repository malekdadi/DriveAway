package com.driveaway.reservation.controller;

import com.driveaway.reservation.dto.CautionRequest;
import com.driveaway.reservation.dto.ChiffreAffairesResponse;
import com.driveaway.reservation.dto.ContratEnRetardResponse;
import com.driveaway.reservation.dto.ContratRequest;
import com.driveaway.reservation.dto.ContratResponse;
import com.driveaway.reservation.dto.DepartRequest;
import com.driveaway.reservation.dto.RetourRequest;
import com.driveaway.reservation.model.StatutContrat;
import com.driveaway.reservation.service.ContratService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

/**
 * Les contrats vivent sous /api/reservations/** pour passer par la route de la Gateway.
 * Le segment littéral "contrats" est prioritaire sur /api/reservations/{id}.
 */
@Tag(name = "Contrats", description = "Contrats de location liés aux réservations confirmées")
@RestController
@RequestMapping("/api/reservations")
public class ContratController {

    private final ContratService service;

    public ContratController(ContratService service) {
        this.service = service;
    }

    @Operation(summary = "Créer un contrat (réservation CONFIRMEE obligatoire)")
    @ApiResponse(responseCode = "201", description = "Contrat créé")
    @ApiResponse(responseCode = "404", description = "Réservation introuvable")
    @ApiResponse(responseCode = "409", description = "Réservation non confirmée, permis non validé ou contrat déjà existant")
    @PostMapping("/contrats")
    public ResponseEntity<ContratResponse> creer(@Valid @RequestBody ContratRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.creer(req));
    }

    /** POST /api/reservations/{id}/contrat (200, contrat créé ou déjà existant · 404 · 409) */
    @Operation(summary = "Fin du parcours client : confirmer la réservation et établir son contrat")
    @ApiResponse(responseCode = "200", description = "Contrat créé, ou contrat déjà existant")
    @ApiResponse(responseCode = "404", description = "Réservation introuvable")
    @ApiResponse(responseCode = "409", description = "Permis non validé, ou réservation annulée, refusée ou terminée")
    @PostMapping("/{reservationId}/contrat")
    public ContratResponse etablir(@PathVariable Long reservationId) {
        return service.etablir(reservationId);
    }

    @Operation(summary = "Lister les contrats (filtre statut, paginé)")
    @GetMapping("/contrats")
    public Page<ContratResponse> lister(@RequestParam(required = false) StatutContrat statut,
                                        @ParameterObject @PageableDefault(size = 10, sort = "idContrat") Pageable pageable) {
        return service.lister(statut, pageable);
    }

    /** GET /api/reservations/contrats/chiffre-affaires?debut=2026-12-01&fin=2026-12-31 */
    @Operation(summary = "Chiffre d'affaires sur une période (dates au format AAAA-MM-JJ)")
    @GetMapping("/contrats/chiffre-affaires")
    public ChiffreAffairesResponse chiffreAffaires(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate debut,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fin) {
        return service.chiffreAffaires(debut, fin);
    }

    /** GET /api/reservations/contrats/en-retard : véhicules non rendus à la date prévue. */
    @Operation(summary = "Contrats en retard (véhicule non rendu)")
    @GetMapping("/contrats/en-retard")
    public List<ContratEnRetardResponse> enRetard() {
        return service.listerEnRetard();
    }

    @Operation(summary = "Consulter un contrat par id")
    @ApiResponse(responseCode = "200", description = "Contrat trouvé")
    @ApiResponse(responseCode = "404", description = "Contrat introuvable")
    @GetMapping("/contrats/{id}")
    public ContratResponse consulter(@PathVariable Long id) {
        return service.consulter(id);
    }

    /** GET /api/reservations/contrats/{id}/pdf  (200 application/pdf · 404) */
    @Operation(summary = "Télécharger le contrat en PDF")
    @ApiResponse(responseCode = "200", description = "Contrat en PDF")
    @ApiResponse(responseCode = "404", description = "Contrat introuvable")
    @GetMapping(value = "/contrats/{id}/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    public ResponseEntity<byte[]> pdf(@PathVariable Long id) {
        ContratService.ContratPdf pdf = service.genererPdf(id);
        ContentDisposition disposition = ContentDisposition.inline()
                .filename("contrat-" + pdf.numeroContrat() + ".pdf")
                .build();
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .contentType(MediaType.APPLICATION_PDF)
                .body(pdf.contenu());
    }

    @Operation(summary = "Consulter un contrat par numéro (ex : CTR-2026-000001)")
    @ApiResponse(responseCode = "200", description = "Contrat trouvé")
    @ApiResponse(responseCode = "404", description = "Contrat introuvable")
    @GetMapping("/contrats/numero/{numero}")
    public ContratResponse consulterParNumero(@PathVariable String numero) {
        return service.consulterParNumero(numero);
    }

    /** GET /reservations/{id}/contrat  (200 · 404) */
    @Operation(summary = "Contrat d'une réservation")
    @ApiResponse(responseCode = "200", description = "Contrat trouvé")
    @ApiResponse(responseCode = "404", description = "Pas de contrat pour cette réservation")
    @GetMapping("/{reservationId}/contrat")
    public ContratResponse consulterParReservation(@PathVariable Long reservationId) {
        return service.consulterParReservation(reservationId);
    }

    @Operation(summary = "Enregistrer le départ du véhicule (contrat signé électroniquement obligatoire)")
    @ApiResponse(responseCode = "200", description = "Départ enregistré")
    @ApiResponse(responseCode = "404", description = "Contrat introuvable")
    @ApiResponse(responseCode = "409", description = "Contrat non signé, permis non validé ou départ déjà enregistré")
    @PatchMapping("/contrats/{id}/depart")
    public ContratResponse depart(@PathVariable Long id, @Valid @RequestBody DepartRequest req) {
        return service.enregistrerDepart(id, req);
    }

    @Operation(summary = "Enregistrer le retour du véhicule")
    @ApiResponse(responseCode = "200", description = "Retour enregistré, montant final calculé")
    @ApiResponse(responseCode = "404", description = "Contrat introuvable")
    @ApiResponse(responseCode = "409", description = "La voiture n'est pas partie, ou le contrat n'est plus en cours")
    @PatchMapping("/contrats/{id}/retour")
    public ContratResponse retour(@PathVariable Long id, @Valid @RequestBody RetourRequest req) {
        return service.enregistrerRetour(id, req);
    }

    @Operation(summary = "Modifier la caution")
    @ApiResponse(responseCode = "200", description = "Caution modifiée")
    @ApiResponse(responseCode = "404", description = "Contrat introuvable")
    @ApiResponse(responseCode = "409", description = "Contrat déjà signé")
    @PatchMapping("/contrats/{id}/caution")
    public ContratResponse caution(@PathVariable Long id, @Valid @RequestBody CautionRequest body) {
        return service.modifierCaution(id, body.caution());
    }

    @Operation(summary = "Résilier un contrat (avant le départ du véhicule)")
    @ApiResponse(responseCode = "200", description = "Contrat résilié")
    @ApiResponse(responseCode = "404", description = "Contrat introuvable")
    @ApiResponse(responseCode = "409", description = "Voiture déjà partie")
    @PatchMapping("/contrats/{id}/resiliation")
    public ContratResponse resilier(@PathVariable Long id) {
        return service.resilier(id);
    }

    @Operation(summary = "Supprimer un contrat non signé (véhicule pas encore parti)")
    @ApiResponse(responseCode = "204", description = "Contrat supprimé")
    @ApiResponse(responseCode = "404", description = "Contrat introuvable")
    @ApiResponse(responseCode = "409", description = "Voiture partie ou contrat signé")
    @DeleteMapping("/contrats/{id}")
    public ResponseEntity<Void> supprimer(@PathVariable Long id) {
        service.supprimer(id);
        return ResponseEntity.noContent().build();
    }
}