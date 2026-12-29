package com.driveaway.reservation.dto.amende;

import com.driveaway.reservation.model.Amende;
import com.driveaway.reservation.model.Contrat;
import com.driveaway.reservation.model.StatutAmende;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

public record AmendeResponse(
        Long idAmende,
        String numeroPv,
        Long vehiculeId,
        String immatriculation,
        LocalDate dateInfraction,
        String motif,
        BigDecimal montant,
        BigDecimal fraisDossier,
        BigDecimal total,
        StatutAmende statut,
        Long reservationId,
        String numeroContrat,
        Long clientId,
        LocalDateTime dateEnregistrement,
        LocalDateTime datePaiement
) {
    public static AmendeResponse from(Amende a) {
        Contrat c = a.getContrat();
        return new AmendeResponse(a.getIdAmende(), a.getNumeroPv(), a.getVehiculeId(), a.getImmatriculation(),
                a.getDateInfraction(), a.getMotif(), a.getMontant(), a.getFraisDossier(),
                a.getMontant().add(a.getFraisDossier()), a.getStatut(),
                c == null ? null : c.getReservation().getIdReservation(), c == null ? null : c.getNumeroContrat(),
                c == null ? null : c.getReservation().getClientId(), a.getDateEnregistrement(), a.getDatePaiement());
    }
}
