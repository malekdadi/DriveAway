package com.driveaway.reservation.model;

/** Cycle de vie d'une voiture semblable proposée à un client de la liste d'attente. */
public enum StatutProposition {
    /** Le client doit répondre ; la voiture est bloquée pour lui. */
    ENVOYEE,
    /** Le client a choisi cette voiture : une réservation a été créée. */
    ACCEPTEE,
    /** Le client n'a voulu d'aucune des voitures proposées. */
    REFUSEE,
    /** Pas de réponse à temps. */
    EXPIREE,
    /** Sans objet : autre voiture choisie, ou demande terminée. */
    RETIREE
}
