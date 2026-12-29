package com.driveaway.reservation.ia;

/**
 * Lit les informations d'un permis de conduire à partir d'une photo.
 * L'IA ne fait que <b>lire</b> : les décisions (nom, âge, validité) sont prises par VerificationPermisService.
 */
public interface LecteurPermis {

    /**
     * @param image     contenu de la photo
     * @param mediaType image/jpeg, image/png, image/webp ou image/gif
     * @throws LecturePermisImpossibleException si l'IA est désactivée, non configurée ou ne répond pas
     */
    PermisLu lire(byte[] image, String mediaType);
}
