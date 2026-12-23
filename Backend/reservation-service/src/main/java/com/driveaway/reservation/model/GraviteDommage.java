package com.driveaway.reservation.model;

/** Gravité d'un dommage : fixe son prix dans la grille tarifaire (driveaway.etat-des-lieux). */
public enum GraviteDommage {
    /** Superficiel : rayure légère, petit éclat, frottement. */
    LEGERE,
    /** Réparation de carrosserie ou remplacement d'une pièce simple : bosse, jante abîmée, rétroviseur. */
    MOYENNE,
    /** Pièce importante ou sécurité : pare-brise fissuré, pneu crevé ou entaillé, choc profond. */
    GRAVE
}
