package com.driveaway.reservation.dto.signature;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Résultat de la vérification d'un contrat (QR code).
 * Les conditions affichées sont celles enregistrées par DriveAway : on les compare au document papier.
 *
 * @param resultat AUTHENTIQUE (sceau intact) ou MODIFIE (les données ne correspondent plus au sceau)
 */
public record VerificationContratResponse(
        boolean authentique,
        String resultat,
        String message,
        String numeroContrat,
        int version,
        LocalDateTime signeLe,
        Long clientId,
        Long vehiculeId,
        LocalDate dateDebut,
        LocalDate dateFinPrevue,
        BigDecimal montantTotal,
        BigDecimal caution,
        String empreinteSha256
) {
}
