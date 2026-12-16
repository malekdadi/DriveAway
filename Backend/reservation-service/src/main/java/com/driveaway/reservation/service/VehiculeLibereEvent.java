package com.driveaway.reservation.service;

/**
 * Événement interne (Spring, pas RabbitMQ) : une réservation a été annulée ou supprimée,
 * le véhicule est peut-être libre pour un client de la liste d'attente.
 */
public record VehiculeLibereEvent(Long vehiculeId) {
}
