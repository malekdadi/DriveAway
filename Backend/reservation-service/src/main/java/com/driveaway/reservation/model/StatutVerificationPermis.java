package com.driveaway.reservation.model;

/** Résultat de la vérification d'un permis. */
public enum StatutVerificationPermis {
    /** Toutes les règles sont respectées. */
    VALIDE,
    /** Au moins une règle n'est pas respectée ou n'a pas pu être lue (nom différent, permis expiré, photo floue...). */
    REFUSE,
    /** Ancien résultat (l'agence contrôlait à la main) : n'est plus produit, gardé pour lire les lignes déjà en base. */
    A_VERIFIER_MANUELLEMENT
}
