package com.driveaway.reservation.messaging;

import com.driveaway.reservation.dto.SurclassementResponse.TypeAttribution;
import com.driveaway.reservation.model.MotifSurclassement;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** Message JSON publié sur "reservation.surclassee" (pour prévenir le client et l'agence). */
public record SurclassementEvenement(
        String evenement,
        Long reservationId,
        Long clientId,
        TypeAttribution type,
        MotifSurclassement motif,
        Long ancienVehiculeId,
        String ancienneCategorie,
        Long nouveauVehiculeId,
        String nouvelleCategorie,
        LocalDate dateDebut,
        LocalDate dateFin,
        BigDecimal montantEstime,
        LocalDateTime date
) {
}
