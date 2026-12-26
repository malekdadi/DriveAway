package tn.driveaway.billing.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Sandbox-only quote. The invoice and its ledger always use TND. */
public record CheckoutPrice(String currency, long minorUnits) {
    public enum DemoCurrency {
        TND("1.00"), EUR("3.50"), USD("3.00");

        private final BigDecimal dinarsPerUnit;

        DemoCurrency(String rate) { dinarsPerUnit = new BigDecimal(rate); }
        public BigDecimal dinarsPerUnit() { return dinarsPerUnit; }

        public CheckoutPrice quote(BigDecimal balance) {
            // Never round the demo charge above the outstanding balance.
            long units = this == TND ? balance.movePointRight(3).longValueExact()
                : balance.divide(dinarsPerUnit, 2, RoundingMode.DOWN).movePointRight(2).longValueExact();
            if (units < 1 || units > 99_999_999L || (this == TND && units % 10 != 0)) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Ce solde ne peut pas être représenté dans la devise de test Stripe.");
            }
            return new CheckoutPrice(name().toLowerCase(java.util.Locale.ROOT), units);
        }
    }
}
