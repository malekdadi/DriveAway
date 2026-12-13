package tn.driveaway.billing.model;

import java.math.BigDecimal;

public record Payment(long id, long factureId, BigDecimal montant, String mode, String statut,
                   String reference) {}
