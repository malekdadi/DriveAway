package com.driveaway.reservation.messaging;

import com.driveaway.reservation.dto.flotte.TransfertObligatoire;

import java.time.LocalDateTime;

/** Message JSON publié sur flotte.transfert : un véhicule doit être déplacé d'une agence à une autre. */
public record TransfertEvenement(
        String evenement,
        TransfertObligatoire transfert,
        LocalDateTime date
) {
}
