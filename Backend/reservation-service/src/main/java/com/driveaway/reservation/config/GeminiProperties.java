package com.driveaway.reservation.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * IA gratuite en ligne, Google Gemini (section "driveaway.ia.gemini" de application.yml).
 *
 * @param url            adresse de l'API
 * @param cle            clé gratuite créée sur aistudio.google.com : jamais dans le code ni sur GitHub
 * @param modele         modèle capable de lire des images
 * @param delaiSecondes  temps maximum d'une réponse
 */
@ConfigurationProperties(prefix = "driveaway.ia.gemini")
public record GeminiProperties(
        @DefaultValue("https://generativelanguage.googleapis.com") String url,
        @DefaultValue("") String cle,
        @DefaultValue("gemini-3.5-flash-lite") String modele,
        @DefaultValue("30") int delaiSecondes
) {
    /** La clé ne doit pas apparaître dans les journaux. */
    @Override
    public String toString() {
        return "GeminiProperties[url=" + url + ", modele=" + modele + "]";
    }
}
