package com.driveaway.reservation.dto.flotte;

import java.time.LocalDate;

/**
 * Un véhicule rendu dans une agence alors que sa réservation suivante part d'une autre agence :
 * il doit être déplacé entre disponibleLe (jour de son retour) et avantLe (jour du départ suivant).
 *
 * @param joursRestants jours entre aujourd'hui et la date limite du transfert
 * @param urgent        true si le transfert doit être fait dans le délai d'urgence configuré
 */
public record TransfertObligatoire(
        Long vehiculeId,
        Long agenceDepartId,
        Long agenceArriveeId,
        LocalDate disponibleLe,
        LocalDate avantLe,
        Long reservationPrecedenteId,
        Long reservationSuivanteId,
        long joursRestants,
        boolean urgent
) {
}
