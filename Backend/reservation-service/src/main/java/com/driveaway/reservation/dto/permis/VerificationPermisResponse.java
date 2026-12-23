package com.driveaway.reservation.dto.permis;

import com.driveaway.reservation.model.StatutVerificationPermis;
import com.driveaway.reservation.model.VerificationPermis;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;

/** Résultat d'une vérification de permis : décision, raisons, et ce que l'IA a lu. */
public record VerificationPermisResponse(
        Long idVerification,
        Long reservationId,
        String conducteur,
        StatutVerificationPermis statut,
        List<String> motifs,
        String nomLu,
        LocalDate dateNaissanceLue,
        LocalDate dateDelivranceLue,
        LocalDate dateExpirationLue,
        String numeroPermisLu,
        String categoriesLues,
        LocalDateTime dateVerification
) {
    public static VerificationPermisResponse from(VerificationPermis v) {
        List<String> motifs = v.getMotifs() == null || v.getMotifs().isBlank()
                ? List.of() : Arrays.asList(v.getMotifs().split(" \\| "));
        return new VerificationPermisResponse(v.getIdVerification(), v.getReservationId(), v.getConducteur(),
                v.getStatut(), motifs, v.getNomLu(), v.getDateNaissanceLue(), v.getDateDelivranceLue(),
                v.getDateExpirationLue(), v.getNumeroPermisLu(), v.getCategoriesLues(), v.getDateVerification());
    }
}
