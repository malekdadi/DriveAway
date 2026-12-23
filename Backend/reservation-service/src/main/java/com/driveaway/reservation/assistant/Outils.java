package com.driveaway.reservation.assistant;

import com.fasterxml.jackson.annotation.JsonClassDescription;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;

/**
 * Outils proposés à Claude. Chaque classe décrit les paramètres d'un outil : le SDK en tire le schéma JSON
 * (mode strict : tous les champs sont obligatoires, d'où « 0 » ou « chaîne vide » pour dire « non précisé »)
 * et le nom de l'outil (RechercherVehicules -> rechercher_vehicules).
 * L'exécution est faite par AssistantOutils, avec les services existants et leurs règles métier.
 */
public final class Outils {

    private Outils() {
    }

    @JsonClassDescription("Liste les véhicules de la flotte avec leur catégorie, leur prix par jour et leur statut. "
            + "À appeler pour trouver les véhicules qui correspondent à la demande (ex. un SUV).")
    public static class RechercherVehicules {
        @JsonPropertyDescription("Catégorie voulue (Citadine, Compacte, Berline, SUV...), chaîne vide pour tout lister")
        public String categorie;
    }

    @JsonClassDescription("Liste les agences (identifiant, nom, ville) pour trouver l'agence de retrait ou de retour "
            + "demandée par le client.")
    public static class ListerAgences {
        @JsonPropertyDescription("Ville recherchée (ex. Tunis), chaîne vide pour toutes les agences")
        public String ville;
    }

    @JsonClassDescription("Calendrier des prix d'un véhicule : pour une durée de location et une fenêtre de dates, "
            + "donne les dates de départ disponibles avec le prix total (remise longue durée et frais d'aller "
            + "simple compris), la meilleure offre et des durées plus avantageuses. Les prix sont ceux qui seront "
            + "facturés.")
    public static class CalendrierPrix {
        @JsonPropertyDescription("Identifiant du véhicule")
        public Long vehiculeId;
        @JsonPropertyDescription("Premier jour de départ possible, format AAAA-MM-JJ")
        public String debutFenetre;
        @JsonPropertyDescription("Dernier jour de retour possible, format AAAA-MM-JJ")
        public String finFenetre;
        @JsonPropertyDescription("Durée de la location en jours (premier et dernier jour compris)")
        public Integer dureeJours;
        @JsonPropertyDescription("Identifiant de l'agence de retrait")
        public Long agenceRetraitId;
        @JsonPropertyDescription("Identifiant de l'agence de retour, 0 pour la même agence que le retrait")
        public Long agenceRetourId;
    }

    @JsonClassDescription("Vérifie si un véhicule est libre sur des dates précises.")
    public static class VerifierDisponibilite {
        @JsonPropertyDescription("Identifiant du véhicule")
        public Long vehiculeId;
        @JsonPropertyDescription("Premier jour de location, format AAAA-MM-JJ")
        public String dateDebut;
        @JsonPropertyDescription("Dernier jour de location, format AAAA-MM-JJ")
        public String dateFin;
    }

    @JsonClassDescription("Réservations du client. Par défaut, seulement celles en cours (en attente ou confirmées).")
    public static class MesReservations {
        @JsonPropertyDescription("true pour inclure aussi les réservations annulées et terminées, false sinon")
        public Boolean toutes;
    }

    @JsonClassDescription("Prépare une réservation pour le client et calcule son prix exact. Ne crée PAS la "
            + "réservation : le client doit la confirmer lui-même avec le bouton « Confirmer ». À appeler une fois "
            + "le véhicule, les dates et l'agence choisis. Une nouvelle proposition remplace la précédente.")
    public static class ProposerReservation {
        @JsonPropertyDescription("Identifiant du véhicule")
        public Long vehiculeId;
        @JsonPropertyDescription("Premier jour de location, format AAAA-MM-JJ")
        public String dateDebut;
        @JsonPropertyDescription("Dernier jour de location, format AAAA-MM-JJ")
        public String dateFin;
        @JsonPropertyDescription("Identifiant de l'agence de retrait")
        public Long agenceRetraitId;
        @JsonPropertyDescription("Identifiant de l'agence de retour, 0 pour la même agence que le retrait")
        public Long agenceRetourId;
    }
}
