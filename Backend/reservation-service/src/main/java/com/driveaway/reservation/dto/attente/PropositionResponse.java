package com.driveaway.reservation.dto.attente;

import com.driveaway.reservation.model.StatutProposition;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * @param montantEstime  prix de toute la location (sans options), calculé comme à la réservation
 * @param differencePrix montantEstime moins le prix de la voiture demandée au départ (négatif = moins cher)
 */
public record PropositionResponse(Long idProposition, Long vehiculeId, BigDecimal prixJournalier,
                                  BigDecimal montantEstime, BigDecimal differencePrix, StatutProposition statut,
                                  LocalDateTime dateEnvoi, LocalDateTime expireA) {
}
