package com.driveaway.reservation.ia;

/**
 * L'IA n'a pas pu lire le permis (désactivée, clé absente, API indisponible, refus).
 * La vérification répond 503 et rien n'est enregistré : le client réessaie.
 */
public class LecturePermisImpossibleException extends RuntimeException {
    public LecturePermisImpossibleException(String message) {
        super(message);
    }

    public LecturePermisImpossibleException(String message, Throwable cause) {
        super(message, cause);
    }
}
