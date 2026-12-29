package com.driveaway.reservation.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Intelligence artificielle (section "driveaway.ia" de application.yml).
 *
 * @param active                     lecture des permis par l'IA activée (sinon : vérification manuelle)
 * @param modele                     modèle Claude utilisé pour lire la photo du permis
 * @param tailleMaxImageKo           taille maximale de la photo envoyée (l'API accepte 5 Mo par image)
 * @param permisObligatoire           si true : pas de contrat, de signature ni de départ sans permis du client
 *                                    VALIDE, et un permis refusé refuse la réservation
 */
@ConfigurationProperties(prefix = "driveaway.ia")
public record IaProperties(
        @DefaultValue("true") boolean active,
        @DefaultValue("claude-opus-5-5") String modele,
        @DefaultValue("5000") int tailleMaxImageKo,
        @DefaultValue("false") boolean permisObligatoire
) {
}
