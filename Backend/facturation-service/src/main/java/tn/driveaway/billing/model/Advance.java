package tn.driveaway.billing.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record Advance(long id, String modele, BigDecimal montant, LocalDateTime date, Long factureId) {}
