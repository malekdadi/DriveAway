package com.driveaway.reservation.dto.options;

/**
 * Disponibilité d'une option dans une agence sur une période.
 *
 * @param stock           exemplaires possédés par l'agence (null si l'option n'a pas de stock : toujours disponible)
 * @param utilisationMax  exemplaires déjà réservés le jour le plus chargé de la période
 * @param restant         exemplaires encore réservables sur toute la période (null si pas de stock)
 */
public record DisponibiliteOptionResponse(
        String code,
        String libelle,
        boolean stockLimite,
        Integer stock,
        Integer utilisationMax,
        Integer restant
) {
}
