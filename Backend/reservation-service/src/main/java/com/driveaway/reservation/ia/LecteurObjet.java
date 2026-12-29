package com.driveaway.reservation.ia;

import com.driveaway.reservation.model.CategorieObjet;

/** Classe un objet d'après sa description (« mes ray-ban » : LUNETTES). La comparaison est faite en Java. */
public interface LecteurObjet {

    /** @throws AnalyseImpossibleException si l'IA est désactivée ou ne répond pas */
    CategorieObjet categorie(String description);
}
