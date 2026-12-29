package com.driveaway.reservation.ia;

/** Lit un avis d'infraction. L'IA ne fait que <b>lire</b> : AmendeService trouve le responsable. */
public interface LecteurAmende {

    /** @throws AnalyseImpossibleException si l'IA est désactivée ou ne répond pas */
    AmendeLue lire(byte[] image);
}
