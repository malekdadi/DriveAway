package com.driveaway.reservation.model;

/** Conclusion de l'état des lieux par l'IA. */
public enum StatutEtatLieux {
    /** Aucun nouveau dommage : la caution est rendue en entier. */
    AUCUN_DOMMAGE,
    /** Nouveaux dommages : leur prix est retenu sur la caution. */
    DOMMAGES_DETECTES,
    /** IA indisponible ou photos impossibles à comparer : l'agent fait l'état des lieux lui-même. */
    A_VERIFIER_MANUELLEMENT
}
