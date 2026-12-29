package com.driveaway.reservation.dto.attente;

/**
 * Voiture libre aux dates de la demande.
 *
 * @param memeCategorie false : catégorie supérieure
 */
public record VehiculeSemblableResponse(Long vehiculeId, String marque, String modele, String immatriculation,
                                        String categorie, boolean memeCategorie) {
}
