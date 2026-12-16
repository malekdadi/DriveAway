package com.driveaway.reservation.dto.flotte;

import com.driveaway.reservation.model.StatutAgence;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Devis des frais d'aller simple.
 *
 * @param statutAgenceRetour situation de l'agence de retour le jour du retour (null si retour dans l'agence de retrait)
 * @param fraisAllerSimple   montant ajouté à la location (négatif = bonus)
 * @param montantTotal       montantLocation + fraisAllerSimple
 * @param explication        phrase lisible par le client
 */
public record TarifAllerSimpleResponse(
        Long agenceRetraitId,
        Long agenceRetourId,
        LocalDate dateRetour,
        StatutAgence statutAgenceRetour,
        BigDecimal montantLocation,
        BigDecimal fraisAllerSimple,
        BigDecimal montantTotal,
        String explication
) {
}
