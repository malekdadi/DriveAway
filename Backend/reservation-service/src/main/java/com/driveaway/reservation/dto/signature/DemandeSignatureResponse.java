package com.driveaway.reservation.dto.signature;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.LocalDateTime;

/**
 * Code OTP envoyé au client.
 *
 * @param codeDemo le code lui-même, présent seulement en mode démo (driveaway.signature.afficher-code-demo)
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record DemandeSignatureResponse(
        Long contratId,
        String numeroContrat,
        LocalDateTime expireA,
        int tentativesAutorisees,
        String message,
        String codeDemo
) {
}
