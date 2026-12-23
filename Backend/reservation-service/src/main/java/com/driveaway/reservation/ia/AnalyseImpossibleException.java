package com.driveaway.reservation.ia;

/**
 * L'IA n'a pas pu analyser les photos (désactivée, clé absente, API indisponible, refus).
 * L'état des lieux passe alors en contrôle manuel par l'agence.
 */
public class AnalyseImpossibleException extends RuntimeException {
    public AnalyseImpossibleException(String message) {
        super(message);
    }

    public AnalyseImpossibleException(String message, Throwable cause) {
        super(message, cause);
    }
}
