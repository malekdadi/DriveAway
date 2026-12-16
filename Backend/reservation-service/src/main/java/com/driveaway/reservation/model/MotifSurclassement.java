package com.driveaway.reservation.model;

/** Raison pour laquelle le véhicule d'une réservation est remplacé. */
public enum MotifSurclassement {
    /** Le véhicule réservé est en panne / en maintenance. */
    PANNE,
    /** Le client précédent n'a pas rendu le véhicule à temps. */
    RETARD_RESTITUTION,
    /** Décision d'un agent (geste commercial, autre). */
    AUTRE,
    /** Déclenché par le contrôle automatique planifié. */
    CONTROLE_AUTOMATIQUE
}
