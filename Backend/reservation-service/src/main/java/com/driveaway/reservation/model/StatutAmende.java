package com.driveaway.reservation.model;

public enum StatutAmende {
    /** Le client avait la voiture : il doit l'amende et les frais de dossier. */
    A_PAYER,
    PAYEE,
    /** Personne n'avait loué la voiture ce jour-là. */
    CHARGE_AGENCE
}
