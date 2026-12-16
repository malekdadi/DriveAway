package com.driveaway.reservation.messaging;

import com.driveaway.reservation.dto.ContratEnRetardResponse;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** Message JSON publié chaque jour sur contrat.retard pour chaque véhicule non rendu à la date prévue. */
public record ContratRetardEvenement(
        String evenement,
        Long contratId,
        String numeroContrat,
        Long reservationId,
        Long clientId,
        Long vehiculeId,
        Long agenceRetourId,
        LocalDate dateFinPrevue,
        long joursRetard,
        BigDecimal fraisRetardActuels,
        LocalDateTime date
) {
    public static ContratRetardEvenement de(String evenement, ContratEnRetardResponse c) {
        return new ContratRetardEvenement(evenement, c.idContrat(), c.numeroContrat(), c.reservationId(),
                c.clientId(), c.vehiculeId(), c.agenceRetourId(), c.dateFinPrevue(), c.joursRetard(),
                c.fraisRetardEstimes(), LocalDateTime.now());
    }
}
