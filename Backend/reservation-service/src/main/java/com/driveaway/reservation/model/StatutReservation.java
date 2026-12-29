package com.driveaway.reservation.model;

public enum StatutReservation {
    EN_ATTENTE, CONFIRMEE, ANNULEE, TERMINEE,
    /** Permis du client refusé : aucun contrat, la voiture est de nouveau libre. */
    REFUSEE
}
