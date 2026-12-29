package com.driveaway.reservation.controller;

import com.driveaway.reservation.dto.etatlieux.DommageRequest;
import com.driveaway.reservation.dto.etatlieux.PhotoEtatLieuxResponse;
import com.driveaway.reservation.dto.etatlieux.RapportEtatLieuxResponse;
import com.driveaway.reservation.exception.BadRequestException;
import com.driveaway.reservation.model.MomentEtatLieux;
import com.driveaway.reservation.model.PhotoEtatLieux;
import com.driveaway.reservation.service.EtatDesLieuxService;
import com.driveaway.reservation.service.EtatDesLieuxService.PhotoRecue;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

@Tag(name = "État des lieux par photos (IA)",
        description = "Photos au départ et au retour, comparées par l'IA Claude : nouveaux dommages chiffrés "
                + "selon leur gravité et retenus sur la caution. L'agent peut écarter un dommage signalé à tort.")
@RestController
@RequestMapping("/api/reservations/contrats/{id}/etat-des-lieux")
public class EtatDesLieuxController {

    private final EtatDesLieuxService service;

    public EtatDesLieuxController(EtatDesLieuxService service) {
        this.service = service;
    }

    @Operation(summary = "Ajouter des photos du véhicule (DEPART ou RETOUR)",
            description = "DEPART : avant d'enregistrer le départ. RETOUR : une fois le véhicule parti. "
                    + "Le nom du fichier sert de libellé (ex. avant-gauche.jpg) : photographier les mêmes vues au "
                    + "départ et au retour. 6 photos maximum par moment, 1,5 Mo maximum chacune.")
    @PostMapping(path = "/photos", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public List<PhotoEtatLieuxResponse> ajouterPhotos(
            @PathVariable Long id,
            @Parameter(description = "DEPART ou RETOUR") @RequestParam MomentEtatLieux moment,
            @Parameter(description = "Photos (JPEG, PNG, WEBP ou GIF)") @RequestPart("photos") List<MultipartFile> photos) {
        List<PhotoRecue> recues = new ArrayList<>();
        for (MultipartFile f : photos) {
            try {
                recues.add(new PhotoRecue(f.getOriginalFilename(), f.getContentType(), f.getBytes()));
            } catch (IOException e) {
                throw new BadRequestException("Photo illisible : " + f.getOriginalFilename());
            }
        }
        return service.ajouterPhotos(id, moment, recues);
    }

    @Operation(summary = "Photos du contrat (sans le contenu : utiliser l'url de chaque photo)")
    @GetMapping("/photos")
    public List<PhotoEtatLieuxResponse> photos(@PathVariable Long id) {
        return service.listerPhotos(id);
    }

    @Operation(summary = "Télécharger une photo")
    @GetMapping("/photos/{photoId}")
    public ResponseEntity<byte[]> photo(@PathVariable Long id, @PathVariable Long photoId) {
        PhotoEtatLieux p = service.photo(id, photoId);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(p.getMediaType())).body(p.getContenu());
    }

    @Operation(summary = "Retirer une photo ratée (avant le départ pour DEPART, avant l'analyse pour RETOUR)")
    @DeleteMapping("/photos/{photoId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void supprimerPhoto(@PathVariable Long id, @PathVariable Long photoId) {
        service.supprimerPhoto(id, photoId);
    }

    @Operation(summary = "Comparer les photos départ / retour par l'IA et chiffrer les nouveaux dommages",
            description = "Prix par gravité : LEGERE 80, MOYENNE 250, GRAVE 800 TND (configurable). "
                    + "Retenue sur la caution = min(total, caution), le reste est à payer. Relancer l'analyse "
                    + "remplace le rapport. IA indisponible ou photos impossibles à comparer : "
                    + "A_VERIFIER_MANUELLEMENT, sans retenue automatique. "
                    + "409 : véhicule pas encore parti, photos manquantes, contrat résilié.")
    @PostMapping("/analyse")
    public RapportEtatLieuxResponse analyser(@PathVariable Long id) {
        return service.analyser(id);
    }

    @Operation(summary = "Dernier état des lieux du contrat (404 s'il n'a pas encore été analysé)")
    @GetMapping
    public RapportEtatLieuxResponse rapport(@PathVariable Long id) {
        return service.rapport(id);
    }

    @Operation(summary = "Ajouter un dommage constaté par l'agent",
            description = "Prix fixé par la gravité. Possible aussi sans analyse de l'IA, une fois le véhicule parti.")
    @PostMapping("/dommages")
    public RapportEtatLieuxResponse ajouterDommage(@PathVariable Long id, @Valid @RequestBody DommageRequest req) {
        return service.ajouterDommage(id, req);
    }

    @Operation(summary = "Corriger un dommage rempli par l'IA, avant la validation",
            description = "Le prix est recalculé selon la gravité. 409 : état des lieux déjà validé.")
    @PatchMapping("/dommages/{numero}")
    public RapportEtatLieuxResponse corriger(@PathVariable Long id, @PathVariable int numero,
                                             @Valid @RequestBody DommageRequest req) {
        return service.corrigerDommage(id, numero, req);
    }

    @Operation(summary = "Terminer un état des lieux à vérifier à la main",
            description = "Les dommages non écartés sont retenus sur la caution ; sans dommage, elle est rendue.")
    @PatchMapping("/validation")
    public RapportEtatLieuxResponse valider(@PathVariable Long id) {
        return service.valider(id);
    }

    @Operation(summary = "Écarter un dommage signalé à tort par l'IA (il n'est plus facturé)",
            description = "numero : celui donné dans le rapport (1 = premier dommage). Montants et caution recalculés.")
    @PatchMapping("/dommages/{numero}/ecarter")
    public RapportEtatLieuxResponse ecarter(@PathVariable Long id, @PathVariable int numero) {
        return service.ecarterDommage(id, numero);
    }
}
