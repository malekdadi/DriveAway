package com.driveaway.reservation.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Paramètres de la signature électronique (section "driveaway.signature" de application.yml).
 *
 * @param dureeValiditeCodeMinutes durée de validité du code OTP
 * @param tentativesMax            nombre d'essais avant blocage du code (il faut alors en demander un nouveau)
 * @param urlVerification          début de l'adresse imprimée dans le QR code (le code de vérification est ajouté à la fin)
 * @param afficherCodeDemo         DÉMO : renvoyer le code OTP dans la réponse HTTP (à désactiver en production)
 */
@ConfigurationProperties(prefix = "driveaway.signature")
public record SignatureProperties(
        @DefaultValue("10") int dureeValiditeCodeMinutes,
        @DefaultValue("3") int tentativesMax,
        @DefaultValue("http://localhost:8080/api/reservations/contrats/verifier/") String urlVerification,
        @DefaultValue("false") boolean afficherCodeDemo
) {
}
