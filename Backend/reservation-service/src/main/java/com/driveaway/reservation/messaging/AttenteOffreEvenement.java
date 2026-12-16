package com.driveaway.reservation.messaging;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** Message JSON publié sur "attente.offre" : une place s'est libérée, le client doit répondre avant expireA. */
public record AttenteOffreEvenement(
        String evenement,
        Long demandeId,
        Long clientId,
        Long vehiculeId,
        LocalDate dateDebut,
        LocalDate dateFin,
        LocalDateTime expireA,
        LocalDateTime date
) {
}
