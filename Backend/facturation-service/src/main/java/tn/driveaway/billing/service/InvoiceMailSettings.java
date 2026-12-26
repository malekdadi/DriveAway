package tn.driveaway.billing.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
record InvoiceMailSettings(
        @Value("${driveaway.mail.from}") String sender,
        @Value("${driveaway.mail.stripe-only}") boolean stripeOnly,
        @Value("${spring.mail.host}") String host,
        @Value("${spring.mail.properties.mail.smtp.auth}") boolean auth,
        @Value("${spring.mail.username}") String username,
        @Value("${spring.mail.password}") String password) {

    boolean configured() {
        return !sender.isBlank() && !host.isBlank() && (!auth || (!username.isBlank() && !password.isBlank()));
    }

    String queue() {
        return stripeOnly ? "A_ENVOYER_STRIPE" : "A_ENVOYER";
    }

    String settledStatus(boolean online) {
        if (stripeOnly && (!online || !configured())) return "NON_ENVOYE";
        return queue();
    }

    @Override
    public String toString() {
        return "InvoiceMailSettings[configured=" + configured() + ", stripeOnly=" + stripeOnly + "]";
    }
}
