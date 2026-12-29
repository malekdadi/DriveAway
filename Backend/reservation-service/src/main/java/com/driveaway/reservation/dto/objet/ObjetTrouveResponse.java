package com.driveaway.reservation.dto.objet;

import com.driveaway.reservation.model.CategorieObjet;
import com.driveaway.reservation.model.CouleurObjet;
import com.driveaway.reservation.model.ObjetTrouve;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public record ObjetTrouveResponse(
        Long idObjetTrouve,
        Long vehiculeId,
        String description,
        CategorieObjet categorie,
        CouleurObjet couleur,
        LocalDate dateTrouve,
        @Schema(description = "null : encore à l'agence") LocalDateTime dateRemise,
        @Schema(description = "Clients qui cherchent un objet ressemblant") List<ObjetPerduResponse> correspondances
) {
    public static ObjetTrouveResponse from(ObjetTrouve t, List<ObjetPerduResponse> correspondances) {
        return new ObjetTrouveResponse(t.getIdObjetTrouve(), t.getVehiculeId(), t.getDescription(), t.getCategorie(),
                t.getCouleur(), t.getDateTrouve(), t.getDateRemise(), correspondances);
    }
}
