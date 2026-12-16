package com.driveaway.reservation.dto.attente;

/** Bilan d'un passage du traitement planifié de la liste d'attente. */
public record TraitementAttenteResponse(int offresExpirees, int demandesExpirees, int offresEnvoyees) {
}
