package com.driveaway.reservation.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.math.BigDecimal;

/**
 * Paramètres du rééquilibrage de la flotte entre agences (section "driveaway.reequilibrage" de application.yml).
 *
 * @param horizonJours        nombre de jours à venir pris en compte pour les départs / retours prévus
 * @param forfaitStandard     frais d'aller simple vers une agence EQUILIBRE (DT)
 * @param forfaitExcedent     frais d'aller simple vers une agence EXCEDENT (DT) : elle a déjà trop de véhicules
 * @param bonusDeficitPourcent remise (% du montant de location) pour un aller simple vers une agence en DEFICIT
 * @param seuilExcedent       stock minimum prévu à partir duquel une agence est en EXCEDENT
 * @param delaiUrgenceJours   un transfert à faire dans ce nombre de jours (ou moins) est URGENT
 */
@ConfigurationProperties(prefix = "driveaway.reequilibrage")
public record ReequilibrageProperties(
        @DefaultValue("14") int horizonJours,
        @DefaultValue("30") BigDecimal forfaitStandard,
        @DefaultValue("60") BigDecimal forfaitExcedent,
        @DefaultValue("5") int bonusDeficitPourcent,
        @DefaultValue("3") int seuilExcedent,
        @DefaultValue("2") int delaiUrgenceJours
) {
}
