package com.driveaway.reservation.ia;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;

import java.util.List;

/**
 * Ce que l'IA a lu sur la photo du permis. Sert aussi de schéma JSON pour la sortie structurée de Claude :
 * la réponse est forcément un objet de cette forme (pas de texte libre à analyser).
 * Une information illisible ou absente est une chaîne vide.
 */
public record PermisLu(
        @JsonPropertyDescription("true si l'image est bien un permis de conduire lisible, false sinon "
                + "(autre document, photo floue, coupée ou trop sombre)")
        boolean lisible,

        @JsonPropertyDescription("Nom et prénom(s) du titulaire, tels qu'écrits sur le permis")
        String nomComplet,

        @JsonPropertyDescription("Date de naissance du titulaire au format AAAA-MM-JJ, chaîne vide si illisible")
        String dateNaissance,

        @JsonPropertyDescription("Date de délivrance du permis au format AAAA-MM-JJ, chaîne vide si illisible")
        String dateDelivrance,

        @JsonPropertyDescription("Date de fin de validité du permis au format AAAA-MM-JJ, chaîne vide si "
                + "illisible ou si le permis n'a pas de date de fin")
        String dateExpiration,

        @JsonPropertyDescription("Numéro du permis, chaîne vide si illisible")
        String numeroPermis,

        @JsonPropertyDescription("Catégories de véhicules autorisées (ex. B, A1), liste vide si illisible")
        List<String> categories,

        @JsonPropertyDescription("Remarque courte si un doute existe (zone illisible, signe de falsification...), "
                + "sinon chaîne vide")
        String remarque
) {
}
