package com.driveaway.reservation.dto.objet;

import com.driveaway.reservation.model.CategorieObjet;
import com.driveaway.reservation.model.CouleurObjet;
import com.driveaway.reservation.model.ObjetPerdu;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

/** Vu par le client : la description de l'objet trouvé n'y est jamais, pour que lui seul puisse la donner. */
public record ObjetPerduResponse(
        Long idObjetPerdu,
        Long reservationId,
        Long clientId,
        Long vehiculeId,
        String description,
        CategorieObjet categorie,
        CouleurObjet couleur,
        @Schema(description = "RECHERCHE, PROPOSE (un objet ressemblant est à l'agence) ou RENDU") Statut statut,
        LocalDateTime dateDeclaration
) {
    public enum Statut { RECHERCHE, PROPOSE, RENDU }

    public static ObjetPerduResponse from(ObjetPerdu p, boolean propose) {
        return new ObjetPerduResponse(p.getIdObjetPerdu(), p.getContrat().getReservation().getIdReservation(),
                p.getContrat().getReservation().getClientId(), p.getVehiculeId(), p.getDescription(),
                p.getCategorie(), p.getCouleur(),
                p.getObjetRendu() != null ? Statut.RENDU : propose ? Statut.PROPOSE : Statut.RECHERCHE,
                p.getDateDeclaration());
    }
}
