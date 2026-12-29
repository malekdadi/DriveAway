package com.driveaway.reservation.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Calendrier des prix "dates flexibles" : pour une durée de location donnée, toutes les dates de départ
 * possibles dans une fenêtre, avec leur prix, leur disponibilité et la demande sur ces jours-là.
 *
 * @param meilleureOffre offre disponible la moins chère (à prix égal : la moins demandée, puis la plus tôt) ;
 *                       null si aucune date n'est disponible
 * @param suggestionsDuree propositions d'allonger la location pour atteindre une remise longue durée
 * @param remisesDuree     remises longue durée en vigueur, à afficher à côté des durées
 */
public record CalendrierPrixResponse(
        Long vehiculeId,
        LocalDate debutFenetre,
        LocalDate finFenetre,
        int dureeJours,
        BigDecimal prixJournalier,
        Long agenceRetraitId,
        Long agenceRetourId,
        int nombreDatesDisponibles,
        Offre meilleureOffre,
        List<Offre> offres,
        List<SuggestionDuree> suggestionsDuree,
        List<RemiseDuree> remisesDuree
) {

    /** À partir de {@code joursMinimum} jours, la location coûte {@code pourcent} % de moins. */
    public record RemiseDuree(int joursMinimum, int pourcent) {
    }

    /**
     * Une date de départ possible. Les montants sont absents (null) si la date n'est pas disponible.
     *
     * @param tauxDemande  part de la flotte déjà réservée sur ces jours, en %
     * @param niveauDemande FAIBLE (< 40 %), MOYENNE (< 75 %) ou FORTE
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Offre(
            LocalDate dateDebut,
            LocalDate dateFin,
            boolean disponible,
            String motifIndisponibilite,
            BigDecimal montantLocation,
            BigDecimal fraisAllerSimple,
            BigDecimal montantTotal,
            BigDecimal prixMoyenParJour,
            BigDecimal tauxDemande,
            NiveauDemande niveauDemande,
            boolean meilleureOffre
    ) {
    }

    public enum NiveauDemande {
        FAIBLE, MOYENNE, FORTE
    }

    /**
     * "Ajoutez N jours et passez de X à Y DT par jour."
     *
     * @param economieParJourPourcent baisse du prix moyen par jour par rapport à la durée demandée
     */
    public record SuggestionDuree(
            int dureeJours,
            int joursEnPlus,
            LocalDate dateDebut,
            LocalDate dateFin,
            BigDecimal montantTotal,
            BigDecimal prixMoyenParJour,
            BigDecimal economieParJourPourcent,
            String message
    ) {
    }
}
