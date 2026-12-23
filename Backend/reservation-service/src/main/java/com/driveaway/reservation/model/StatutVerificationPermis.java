package com.driveaway.reservation.model;

/** Résultat de la vérification d'un permis. */
public enum StatutVerificationPermis {
    /** Toutes les règles sont respectées. */
    VALIDE,
    /** Au moins une règle n'est pas respectée (nom différent, permis expiré, conducteur trop jeune...). */
    REFUSE,
    /** L'IA n'a pas pu lire le permis, ou une information manque : l'agence contrôle le permis à la main. */
    A_VERIFIER_MANUELLEMENT
}
