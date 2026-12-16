package com.driveaway.reservation.dto;

import com.driveaway.reservation.client.VehiculeDto;
import com.driveaway.reservation.model.MotifSurclassement;

import java.math.BigDecimal;

/**
 * Résultat d'un remplacement de véhicule.
 *
 * @param type EQUIVALENT (même catégorie) ou SURCLASSEMENT (catégorie supérieure) ; le prix ne change jamais
 */
public record SurclassementResponse(
        Long reservationId,
        TypeAttribution type,
        MotifSurclassement motif,
        VehiculeResume ancienVehicule,
        VehiculeResume nouveauVehicule,
        BigDecimal prixJournalier,
        BigDecimal montantEstime,
        String message
) {

    public enum TypeAttribution { EQUIVALENT, SURCLASSEMENT }

    public record VehiculeResume(Long idVehicule, String immatriculation, String marque, String modele,
                                 String categorie) {
        public static VehiculeResume de(VehiculeDto v) {
            return new VehiculeResume(v.idVehicule(), v.immatriculation(), v.marque(), v.modele(), v.nomCategorie());
        }
    }
}
