package com.driveaway.reservation.ia;

/**
 * L'IA n'a pas pu lire le permis (désactivée, clé absente, API indisponible, refus).
 * Ce n'est pas une erreur pour le client : la vérification passe en contrôle manuel par l'agence.
 */
public class LecturePermisImpossibleException extends RuntimeException {
    public LecturePermisImpossibleException(String message) {
        super(message);
    }

    public LecturePermisImpossibleException(String message, Throwable cause) {
        super(message, cause);
    }
}
