package com.driveaway.reservation.dto.objet;

import com.driveaway.reservation.model.CategorieObjet;
import com.driveaway.reservation.model.CouleurObjet;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Fiche proposée, à vérifier. null : à choisir soi-même. Rien n'est enregistré.")
public record FicheObjetResponse(CategorieObjet categorie, CouleurObjet couleur) {
}
