package com.driveaway.reservation.assistant;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Réservation préparée par l'assistant, en attente de la confirmation du client. */
public record Proposition(
        Long vehiculeId,
        String marque,
        String modele,
        String categorie,
        LocalDate dateDebut,
        LocalDate dateFin,
        int dureeJours,
        Long agenceRetraitId,
        Long agenceRetourId,
        BigDecimal prixJournalier,
        BigDecimal montantLocation,
        BigDecimal fraisAllerSimple,
        BigDecimal montantTotal
) {
}
