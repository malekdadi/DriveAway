package com.driveaway.reservation.ia;

import java.util.List;

/**
 * Compare les photos d'un véhicule au départ et au retour pour trouver les nouveaux dommages.
 * L'IA décrit ce qu'elle voit ; le prix et la retenue sur caution sont calculés par EtatDesLieuxService.
 */
public interface AnalyseurDommages {

    /** @throws AnalyseImpossibleException si l'IA est désactivée, non configurée ou ne répond pas */
    AnalyseDommages comparer(List<PhotoAAnalyser> depart, List<PhotoAAnalyser> retour);

    /** true : résultat proposé seulement, aucune retenue sur la caution avant la validation de l'agent. */
    default boolean aConfirmer() {
        return false;
    }
}
