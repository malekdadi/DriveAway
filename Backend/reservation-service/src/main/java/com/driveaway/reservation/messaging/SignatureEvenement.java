package com.driveaway.reservation.messaging;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.LocalDateTime;

/**
 * Message JSON publié sur contrat.signature.code (le code OTP à transmettre au client)
 * et sur contrat.signe (le contrat vient d'être signé).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record SignatureEvenement(
        String evenement,
        Long contratId,
        String numeroContrat,
        Long clientId,
        String code,
        LocalDateTime expireA,
        LocalDateTime signeLe,
        String urlVerification,
        LocalDateTime date
) {
}
