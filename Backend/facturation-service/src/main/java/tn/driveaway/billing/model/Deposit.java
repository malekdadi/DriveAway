package tn.driveaway.billing.model;

import java.math.BigDecimal;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record Deposit(@NotBlank String vehicule, @NotNull @DecimalMin("0.01") @Digits(integer=8, fraction=2) BigDecimal montant) {}
