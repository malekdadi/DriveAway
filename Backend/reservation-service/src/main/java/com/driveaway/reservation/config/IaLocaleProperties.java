package com.driveaway.reservation.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * IA gratuite installée sur le serveur avec Ollama (section "driveaway.ia.locale" de application.yml).
 *
 * @param url            adresse d'Ollama
 * @param modele         modèle capable de lire des images
 * @param delaiSecondes  temps maximum d'une lecture (la première charge le modèle en mémoire)
 */
@ConfigurationProperties(prefix = "driveaway.ia.locale")
public record IaLocaleProperties(
        @DefaultValue("http://127.0.0.1:11434") String url,
        @DefaultValue("qwen3-vl:2b-instruct-q4_K_M") String modele,
        @DefaultValue("120") int delaiSecondes
) {
}
