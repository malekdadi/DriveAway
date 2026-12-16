package com.driveaway.reservation.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.util.List;

/**
 * Paramètres du surclassement automatique (section "driveaway.surclassement" de application.yml).
 *
 * @param ordreCategories      catégories de vehicule-service, de la moins chère à la plus haut de gamme.
 *                             Une catégorie absente de la liste (ex. Utilitaire) n'est jamais proposée.
 * @param statutsIndisponibles statuts vehicule-service qui empêchent d'attribuer un véhicule
 * @param horizonJours         le contrôle automatique traite les réservations qui commencent dans ce nombre de jours
 */
@ConfigurationProperties(prefix = "driveaway.surclassement")
public record SurclassementProperties(
        @DefaultValue({"Citadine", "Compacte", "Berline", "SUV"}) List<String> ordreCategories,
        @DefaultValue({"EN_MAINTENANCE", "HORS_SERVICE"}) List<String> statutsIndisponibles,
        @DefaultValue("3") int horizonJours
) {

    /** Rang de la catégorie dans {@link #ordreCategories} (insensible à la casse), -1 si non classée. */
    public int rang(String nomCategorie) {
        if (nomCategorie == null) {
            return -1;
        }
        for (int i = 0; i < ordreCategories.size(); i++) {
            if (ordreCategories.get(i).equalsIgnoreCase(nomCategorie.trim())) {
                return i;
            }
        }
        return -1;
    }

    public boolean estIndisponible(String statutVehicule) {
        return statutVehicule != null
                && statutsIndisponibles.stream().anyMatch(s -> s.equalsIgnoreCase(statutVehicule));
    }
}
