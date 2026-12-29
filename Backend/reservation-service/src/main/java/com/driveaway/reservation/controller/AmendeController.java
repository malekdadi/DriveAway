package com.driveaway.reservation.controller;

import com.driveaway.reservation.dto.amende.AmendeRequest;
import com.driveaway.reservation.dto.amende.AmendeResponse;
import com.driveaway.reservation.dto.amende.LectureAmendeResponse;
import com.driveaway.reservation.dto.amende.ResponsablesResponse;
import com.driveaway.reservation.exception.BadRequestException;
import com.driveaway.reservation.service.AmendeService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.LocalDate;
import java.util.List;

@Tag(name = "Amendes (IA gratuite)",
        description = "L'IA gratuite (Gemini) lit la photo du PV, le service trouve le client qui avait la voiture.")
@RestController
@RequestMapping("/api/reservations")
public class AmendeController {

    private final AmendeService service;

    public AmendeController(AmendeService service) {
        this.service = service;
    }

    @Operation(summary = "Étape 1 : lire la photo du PV",
            description = "Rien n'est enregistré et la photo n'est pas gardée. message : photo floue, pas un PV ou "
                    + "IA arrêtée, la fiche est alors à remplir à la main.")
    @ApiResponse(responseCode = "200", description = "Fiche lue, à vérifier")
    @ApiResponse(responseCode = "413", description = "Fichier trop lourd")
    @PostMapping(path = "/amendes/lecture", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public LectureAmendeResponse lire(
            @Parameter(description = "Photo du PV (JPEG, PNG ou WEBP)") @RequestPart("image") MultipartFile image) {
        try {
            return service.lire(image.getBytes(), image.getContentType());
        } catch (IOException e) {
            throw new BadRequestException("Image illisible : " + e.getMessage());
        }
    }

    @Operation(summary = "Étape 2 : qui avait la voiture ce jour-là ?",
            description = "locations vide : à la charge de l'agence. 404 : plaque inconnue. "
                    + "503 : vehicule-service arrêté.")
    @ApiResponse(responseCode = "200", description = "Clients qui avaient la voiture ce jour-là")
    @ApiResponse(responseCode = "404", description = "Plaque inconnue")
    @ApiResponse(responseCode = "503", description = "Le service véhicules ne répond pas")
    @GetMapping("/amendes/responsable")
    public ResponsablesResponse chercher(@RequestParam String immatriculation,
                                         @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return service.chercher(immatriculation, date);
    }

    @Operation(summary = "Étape 3 : enregistrer l'amende",
            description = "Client trouvé : amende + frais de dossier, et il est prévenu. 404 : plaque inconnue. "
                    + "409 : PV déjà traité, ou plusieurs clients ce jour-là (indiquer contratId).")
    @ApiResponse(responseCode = "201", description = "Amende enregistrée")
    @ApiResponse(responseCode = "404", description = "Plaque inconnue")
    @ApiResponse(responseCode = "409", description = "PV déjà traité, ou plusieurs clients ce jour-là")
    @ApiResponse(responseCode = "503", description = "Le service véhicules ne répond pas")
    @PostMapping("/amendes")
    @ResponseStatus(HttpStatus.CREATED)
    public AmendeResponse enregistrer(@Valid @RequestBody AmendeRequest req) {
        return service.enregistrer(req);
    }

    @Operation(summary = "Toutes les amendes, la plus récente d'abord")
    @GetMapping("/amendes")
    public List<AmendeResponse> lister() {
        return service.lister();
    }

    @Operation(summary = "Amendes d'une réservation (côté client)")
    @GetMapping("/{id}/amendes")
    public List<AmendeResponse> parReservation(@PathVariable Long id) {
        return service.parReservation(id);
    }

    @Operation(summary = "Noter que le client a payé")
    @ApiResponse(responseCode = "200", description = "Amende payée")
    @ApiResponse(responseCode = "404", description = "Amende introuvable")
    @ApiResponse(responseCode = "409", description = "Amende déjà payée, ou à la charge de l'agence")
    @PatchMapping("/amendes/{amendeId}/paiement")
    public AmendeResponse payer(@PathVariable Long amendeId) {
        return service.payer(amendeId);
    }

    @Operation(summary = "Supprimer une amende saisie par erreur (409 si elle est payée)")
    @ApiResponse(responseCode = "204", description = "Amende supprimée")
    @ApiResponse(responseCode = "404", description = "Amende introuvable")
    @ApiResponse(responseCode = "409", description = "Amende déjà payée")
    @DeleteMapping("/amendes/{amendeId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void supprimer(@PathVariable Long amendeId) {
        service.supprimer(amendeId);
    }
}
