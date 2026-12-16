package com.driveaway.reservation.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.util.List;

/**
 * Règles des options (section "driveaway.options" de application.yml).
 *
 * @param ageMinimumConducteur           âge minimal d'un conducteur supplémentaire à la date de début
 * @param assuranceObligatoire           code de l'option d'assurance imposée pour certaines catégories
 * @param categoriesAssuranceObligatoire catégories de véhicules pour lesquelles cette assurance est obligatoire
 */
@ConfigurationProperties(prefix = "driveaway.options")
public record OptionsProperties(
        @DefaultValue("21") int ageMinimumConducteur,
        @DefaultValue("ASSURANCE_TOUS_RISQUES") String assuranceObligatoire,
        @DefaultValue("SUV") List<String> categoriesAssuranceObligatoire
) {
    public boolean assuranceObligatoirePour(String categorie) {
        return categorie != null && categoriesAssuranceObligatoire.stream().anyMatch(categorie::equalsIgnoreCase);
    }
}
