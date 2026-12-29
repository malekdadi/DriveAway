package com.driveaway.reservation.ia;

/** Une photo envoyée à l'IA : nom de la vue (ex. avant-gauche.jpg), type et contenu. */
public record PhotoAAnalyser(String nom, String mediaType, byte[] contenu) {
}
