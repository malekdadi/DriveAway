package com.driveaway.reservation.config;

import com.driveaway.reservation.model.GraviteDommage;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.math.BigDecimal;

/**
 * État des lieux par photos (section "driveaway.etat-des-lieux" de application.yml).
 *
 * @param tarifLegere         prix d'un dommage LEGERE (TND)
 * @param tarifMoyenne        prix d'un dommage MOYENNE (TND)
 * @param tarifGrave          prix d'un dommage GRAVE (TND)
 * @param photosMaxParMoment  nombre maximum de photos au départ, et au retour
 * @param tailleMaxPhotoKo    taille maximale d'une photo (toutes les photos partent dans une seule requête)
 */
@ConfigurationProperties(prefix = "driveaway.etat-des-lieux")
public record EtatDesLieuxProperties(
        @DefaultValue("80") BigDecimal tarifLegere,
        @DefaultValue("250") BigDecimal tarifMoyenne,
        @DefaultValue("800") BigDecimal tarifGrave,
        @DefaultValue("6") int photosMaxParMoment,
        @DefaultValue("1500") int tailleMaxPhotoKo
) {
    public BigDecimal tarif(GraviteDommage gravite) {
        return switch (gravite) {
            case LEGERE -> tarifLegere;
            case MOYENNE -> tarifMoyenne;
            case GRAVE -> tarifGrave;
        };
    }
}
