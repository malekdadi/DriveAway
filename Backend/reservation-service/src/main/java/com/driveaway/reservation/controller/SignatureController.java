package com.driveaway.reservation.controller;

import com.driveaway.reservation.dto.ContratResponse;
import com.driveaway.reservation.dto.signature.DemandeSignatureResponse;
import com.driveaway.reservation.dto.signature.SignatureRequest;
import com.driveaway.reservation.dto.signature.VerificationContratResponse;
import com.driveaway.reservation.exception.ResourceNotFoundException;
import com.driveaway.reservation.service.SignatureService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.format.DateTimeFormatter;

import static org.springframework.web.util.HtmlUtils.htmlEscape;

/**
 * Signature électronique et vérification des contrats.
 * Sous /api/reservations/** pour passer par la route de la Gateway.
 */
@Tag(name = "Signature électronique", description = "Signature par code OTP, sceau HMAC-SHA256 et vérification par QR code")
@RestController
@RequestMapping("/api/reservations/contrats")
public class SignatureController {

    private static final DateTimeFormatter FORMAT = DateTimeFormatter.ofPattern("dd/MM/yyyy 'à' HH:mm");

    private final SignatureService service;

    public SignatureController(SignatureService service) {
        this.service = service;
    }

    /** POST /api/reservations/contrats/{id}/signature/code */
    @Operation(summary = "1. Envoyer au client un code de signature à 6 chiffres")
    @ApiResponse(responseCode = "200", description = "Code envoyé au client")
    @ApiResponse(responseCode = "404", description = "Contrat introuvable")
    @ApiResponse(responseCode = "409", description = "Contrat déjà signé, permis non validé ou code envoyé il y a trop peu de temps")
    @PostMapping("/{id}/signature/code")
    public DemandeSignatureResponse demanderCode(@PathVariable Long id) {
        return service.demanderCode(id);
    }

    /** POST /api/reservations/contrats/{id}/signature  {"code":"482913"} */
    @Operation(summary = "2. Signer le contrat avec le code reçu (le contrat est alors scellé)")
    @ApiResponse(responseCode = "200", description = "Contrat signé et scellé")
    @ApiResponse(responseCode = "404", description = "Contrat introuvable")
    @ApiResponse(responseCode = "409", description = "Contrat déjà signé, code expiré ou trop de tentatives")
    @PostMapping("/{id}/signature")
    public ContratResponse signer(@PathVariable Long id, @Valid @RequestBody SignatureRequest req) {
        return service.signer(id, req.code());
    }

    /** GET /api/reservations/contrats/verifier/{code} (JSON) */
    @Operation(summary = "3. Vérifier l'authenticité d'un contrat (code du QR code)")
    @ApiResponse(responseCode = "200", description = "Résultat de la vérification")
    @ApiResponse(responseCode = "404", description = "Aucun contrat pour ce code")
    @GetMapping(value = "/verifier/{code}", produces = MediaType.APPLICATION_JSON_VALUE)
    public VerificationContratResponse verifier(@PathVariable String code) {
        return service.verifier(code);
    }

    /** Même adresse ouverte dans un navigateur (scan du QR code avec un téléphone) : page HTML lisible. */
    @GetMapping(value = "/verifier/{code}", produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> verifierPage(@PathVariable String code) {
        try {
            return ResponseEntity.ok(pageResultat(service.verifier(code)));
        } catch (ResourceNotFoundException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(page("#b41e1e", "&#10060;",
                    "Document non reconnu",
                    "Aucun contrat DriveAway ne correspond à ce QR code. Ce document n'est pas un contrat "
                            + "DriveAway authentique.", ""));
        }
    }

    private static String pageResultat(VerificationContratResponse v) {
        String couleur = v.authentique() ? "#00783c" : "#b41e1e";
        String icone = v.authentique() ? "&#9989;" : "&#10060;";
        String titre = v.authentique() ? "Contrat authentique" : "Contrat modifié après signature";
        String details = """
                <table>
                  <tr><th>N° de contrat</th><td>%s</td></tr>
                  <tr><th>Version</th><td>%s</td></tr>
                  <tr><th>Signé le</th><td>%s</td></tr>
                  <tr><th>Client</th><td>%s</td></tr>
                  <tr><th>Véhicule</th><td>%s</td></tr>
                  <tr><th>Début</th><td>%s</td></tr>
                  <tr><th>Fin prévue</th><td>%s</td></tr>
                  <tr><th>Montant total</th><td>%s TND</td></tr>
                  <tr><th>Caution</th><td>%s TND</td></tr>
                </table>
                <p class="sceau">Sceau (HMAC-SHA256) : %s</p>
                """.formatted(
                htmlEscape(v.numeroContrat()),
                v.version() == 1 ? "1 (original)" : v.version() + " (avenant)",
                v.signeLe().format(FORMAT), v.clientId(), v.vehiculeId(), v.dateDebut(), v.dateFinPrevue(),
                v.montantTotal(), v.caution(), htmlEscape(v.empreinteSha256()));
        return page(couleur, icone, titre, htmlEscape(v.message()), details);
    }

    private static String page(String couleur, String icone, String titre, String message, String details) {
        return """
                <!DOCTYPE html>
                <html lang="fr"><head><meta charset="UTF-8">
                <meta name="viewport" content="width=device-width, initial-scale=1">
                <title>DriveAway - Vérification de contrat</title>
                <style>
                  body { font-family: system-ui, sans-serif; margin: 0; background: #f4f4f4; color: #222; }
                  .carte { max-width: 520px; margin: 24px auto; background: #fff; border-radius: 12px;
                           box-shadow: 0 2px 10px rgba(0,0,0,.1); overflow: hidden; }
                  .bandeau { background: %1$s; color: #fff; padding: 20px; text-align: center; }
                  .bandeau .icone { font-size: 48px; }
                  .bandeau h1 { margin: 8px 0 0; font-size: 22px; }
                  .contenu { padding: 20px; }
                  table { width: 100%%; border-collapse: collapse; margin-top: 12px; }
                  th, td { text-align: left; padding: 8px; border-bottom: 1px solid #eee; font-size: 14px; }
                  th { color: #666; font-weight: 600; width: 45%%; }
                  .sceau { font-family: monospace; font-size: 11px; color: #777; word-break: break-all; }
                  .marque { text-align: center; color: #999; font-size: 12px; padding-bottom: 16px; }
                </style></head>
                <body><div class="carte">
                  <div class="bandeau"><div class="icone">%2$s</div><h1>%3$s</h1></div>
                  <div class="contenu"><p>%4$s</p>%5$s</div>
                  <div class="marque">DriveAway - service de vérification des contrats</div>
                </div></body></html>
                """.formatted(couleur, icone, titre, message, details);
    }
}
