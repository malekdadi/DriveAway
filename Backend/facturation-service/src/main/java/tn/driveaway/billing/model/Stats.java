package tn.driveaway.billing.model;

import java.math.BigDecimal;

public record Stats(int factures, long reglees, BigDecimal total, BigDecimal cautions, BigDecimal solde) {}
