package com.driveaway.reservation.model;

/** Cycle de vie d'une inscription en liste d'attente. */
public enum StatutDemandeAttente {
    /** Dans la file, en attente qu'une place se libère. */
    EN_ATTENTE,
    /** Une place s'est libérée : le client a une offre limitée dans le temps (véhicule bloqué pour lui). */
    OFFRE_ENVOYEE,
    /** Le client a accepté : une réservation a été créée. */
    ACCEPTEE,
    /** Le client a refusé l'offre. */
    REFUSEE,
    /** L'offre n'a pas reçu de réponse à temps, ou la date de début est passée. */
    EXPIREE,
    /** Le client s'est retiré de la file. */
    ANNULEE
}
