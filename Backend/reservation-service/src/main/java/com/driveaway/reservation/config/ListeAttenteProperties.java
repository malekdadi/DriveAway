package com.driveaway.reservation.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Paramètres de la liste d'attente (section "driveaway.liste-attente" de application.yml).
 *
 * @param dureeOffreMinutes temps laissé au client pour accepter une offre ; le véhicule lui est réservé pendant ce délai
 */
@ConfigurationProperties(prefix = "driveaway.liste-attente")
public record ListeAttenteProperties(
        @DefaultValue("120") int dureeOffreMinutes
) {
}
