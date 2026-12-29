package com.driveaway.reservation.ia;

/**
 * Repère dans le récit d'un client le jour, le lieu et les dégâts d'un accident.
 * L'IA ne fait que <b>recopier</b> : AccidentService vérifie chaque élément et prend les décisions.
 */
public interface LecteurRecitAccident {

    /** @throws AnalyseImpossibleException si l'IA est désactivée ou ne répond pas */
    RecitLu lire(String recit);
}
