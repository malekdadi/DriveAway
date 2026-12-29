package com.driveaway.reservation.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.math.BigDecimal;

/**
 * Amendes reçues par l'agence (section "driveaway.amende" de application.yml).
 *
 * @param fraisDossier ajoutés à l'amende quand le client est responsable (TND)
 */
@ConfigurationProperties(prefix = "driveaway.amende")
public record AmendeProperties(@DefaultValue("20") BigDecimal fraisDossier) {
}
