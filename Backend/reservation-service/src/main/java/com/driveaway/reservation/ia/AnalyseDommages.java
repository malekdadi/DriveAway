package com.driveaway.reservation.ia;

import com.driveaway.reservation.model.GraviteDommage;
import com.driveaway.reservation.model.TypeDommage;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;

import java.util.List;

/**
 * Résultat de la comparaison des photos départ / retour. Sert de schéma JSON pour la sortie structurée
 * de Claude : la réponse a forcément cette forme.
 */
public record AnalyseDommages(
        @JsonPropertyDescription("true si les photos de départ et de retour montrent les mêmes parties du "
                + "véhicule assez nettement pour être comparées ; false sinon (angles différents, flou, "
                + "nuit, véhicule différent)")
        boolean photosComparables,

        @JsonPropertyDescription("Dommages visibles au RETOUR et absents au DÉPART. Liste vide s'il n'y en a pas. "
                + "Un dommage déjà visible au départ n'est jamais listé.")
        List<DommageVu> nouveauxDommages,

        @JsonPropertyDescription("Remarque courte pour l'agent (zone non photographiée au départ, doute, "
                + "saleté qui cache la carrosserie...), sinon chaîne vide")
        String remarque
) {

    public record DommageVu(
            @JsonPropertyDescription("Nature du dommage")
            TypeDommage type,

            @JsonPropertyDescription("LEGERE : superficiel (rayure légère, petit éclat). MOYENNE : bosse, jante "
                    + "abîmée, rétroviseur cassé. GRAVE : pare-brise fissuré, pneu crevé ou entaillé, choc profond.")
            GraviteDommage gravite,

            @JsonPropertyDescription("Où se trouve le dommage, ex. « portière avant gauche », « pare-chocs arrière »")
            String emplacement,

            @JsonPropertyDescription("Description en une phrase, ex. « rayure d'environ 15 cm sous la poignée »")
            String description,

            @JsonPropertyDescription("Numéro de la photo de RETOUR où le dommage est le plus visible (1, 2, ...)")
            int photoRetour
    ) {
    }
}
