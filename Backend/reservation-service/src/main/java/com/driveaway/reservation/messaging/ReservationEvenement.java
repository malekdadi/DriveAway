package com.driveaway.reservation.messaging;

import com.driveaway.reservation.model.MotifAnnulation;
import com.driveaway.reservation.model.Reservation;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Message JSON publié pour reservation.confirmee, reservation.annulee et reservation.rappel.
 * Les champs liés à l'annulation (motif, fraisAnnulation) sont omis quand ils sont vides.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ReservationEvenement(
        String evenement,
        Long reservationId,
        Long clientId,
        Long vehiculeId,
        Long agenceRetraitId,
        Long agenceRetourId,
        LocalDate dateDebut,
        LocalDate dateFin,
        BigDecimal montantEstime,
        MotifAnnulation motif,
        BigDecimal fraisAnnulation,
        LocalDateTime date
) {
    public static ReservationEvenement de(String evenement, Reservation r) {
        return new ReservationEvenement(evenement, r.getIdReservation(), r.getClientId(), r.getVehiculeId(),
                r.getAgenceRetraitId(), r.getAgenceRetourId(), r.getDateDebut(), r.getDateFin(),
                r.getMontantEstime(), r.getMotifAnnulation(), r.getFraisAnnulation(), LocalDateTime.now());
    }
}
