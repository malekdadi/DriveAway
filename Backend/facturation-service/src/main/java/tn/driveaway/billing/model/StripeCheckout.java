package tn.driveaway.billing.model;

import java.math.BigDecimal;

public record StripeCheckout(long invoiceId, String sessionId, BigDecimal amount, String state, CheckoutPrice price) {
    public boolean open() { return "OPEN".equals(state); }
}
