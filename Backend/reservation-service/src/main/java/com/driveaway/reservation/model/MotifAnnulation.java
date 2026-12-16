package com.driveaway.reservation.model;

/** Origine de l'annulation d'une réservation (utile aux notifications et aux statistiques). */
public enum MotifAnnulation {
    /** Le client a annulé lui-même (PATCH /{id}/annulation). */
    CLIENT,
    /** Réservation EN_ATTENTE non confirmée dans les 24 h : annulée par le système. */
    EXPIRATION,
    /** Le contrat lié a été résilié. */
    RESILIATION
}
