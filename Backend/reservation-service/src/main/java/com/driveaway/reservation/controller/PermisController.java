package com.driveaway.reservation.controller;

import com.driveaway.reservation.dto.permis.VerificationPermisResponse;
import com.driveaway.reservation.exception.BadRequestException;
import com.driveaway.reservation.service.VerificationPermisService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;

@Tag(name = "Vérification du permis (IA)",
        description = "Photo du permis lue par l'IA Claude, puis règles métier : nom, âge minimum, validité "
                + "sur toute la location. L'IA lit, le service décide.")
@RestController
@RequestMapping("/api/reservations")
public class PermisController {

    private final VerificationPermisService service;

    public PermisController(VerificationPermisService service) {
        this.service = service;
    }

    @Operation(summary = "Vérifier un permis à partir de sa photo",
            description = "Sans « conducteur » : permis du client qui a réservé. Avec « conducteur » : permis d'un "
                    + "conducteur supplémentaire déjà déclaré dans les options. Résultat : VALIDE ou REFUSE, avec "
                    + "les raisons (photo illisible comprise). L'IA et les règles décident seules, sans l'agence. "
                    + "503 : IA indisponible, rien n'est enregistré, à réessayer. "
                    + "400 : image absente, trop lourde ou d'un format non pris en charge. La photo n'est pas conservée.")
    @ApiResponse(responseCode = "201", description = "Permis vérifié : VALIDE ou REFUSE, avec les raisons")
    @ApiResponse(responseCode = "404", description = "Réservation introuvable")
    @ApiResponse(responseCode = "409", description = "La réservation est annulée, refusée ou terminée")
    @ApiResponse(responseCode = "413", description = "Fichier trop lourd")
    @ApiResponse(responseCode = "503", description = "IA ou compte client indisponible, rien n'est enregistré")
    @PostMapping(path = "/{id}/permis", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public VerificationPermisResponse verifier(
            @PathVariable Long id,
            @Parameter(description = "Photo du permis (JPEG, PNG, WEBP ou GIF, 5 Mo maximum)")
            @RequestPart("image") MultipartFile image,
            @Parameter(description = "Nom d'un conducteur supplémentaire (vide pour le client)")
            @RequestParam(value = "conducteur", required = false) String conducteur) {
        try {
            return service.verifier(id, conducteur, image.getBytes(), image.getContentType());
        } catch (IOException e) {
            throw new BadRequestException("Image illisible : " + e.getMessage());
        }
    }

    @Operation(summary = "Historique des vérifications de permis d'une réservation (la plus récente d'abord)")
    @ApiResponse(responseCode = "200", description = "Vérifications du permis")
    @ApiResponse(responseCode = "404", description = "Réservation introuvable")
    @GetMapping("/{id}/permis")
    public List<VerificationPermisResponse> lister(@PathVariable Long id) {
        return service.lister(id);
    }
}
