package tn.driveaway.billing.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.stripe.StripeClient;
import com.stripe.exception.InvalidRequestException;
import com.stripe.exception.StripeException;
import com.stripe.model.checkout.Session;
import com.stripe.net.RequestOptions;
import com.stripe.net.Webhook;
import com.stripe.param.checkout.SessionCreateParams;
import com.stripe.param.checkout.SessionCreateParams.LineItem;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import tn.driveaway.billing.model.Invoice;
import tn.driveaway.billing.model.CheckoutPrice;
import tn.driveaway.billing.model.StripeCheckout;

@Service
public class StripePaymentService {
    private static final Set<String> EVENTS = Set.of("checkout.session.completed",
        "checkout.session.expired", "checkout.session.async_payment_succeeded",
        "checkout.session.async_payment_failed");
    private final StripeClient client;
    private final CheckoutPrice.DemoCurrency currency;
    private final String webhookSecret;
    private final String successUrl;
    private final String cancelUrl;
    private final ObjectMapper json;

    StripePaymentService(@Value("${driveaway.stripe.secret-key}") String key,
                         @Value("${driveaway.stripe.publishable-key}") String publishable,
                         @Value("${driveaway.stripe.webhook-secret}") String webhookSecret,
                         @Value("${driveaway.stripe.success-url}") String successUrl,
                         @Value("${driveaway.stripe.cancel-url}") String cancelUrl,
                         @Value("${driveaway.stripe.test-currency}") CheckoutPrice.DemoCurrency currency,
                         ObjectMapper json) {
        this.currency = currency;
        if ((!key.isBlank() && !key.matches("sk_test_[A-Za-z0-9]+"))
                || (!publishable.isBlank() && !publishable.matches("pk_test_[A-Za-z0-9]+"))
                || (!webhookSecret.isBlank() && !webhookSecret.startsWith("whsec_"))) {
            throw new IllegalArgumentException("Configuration Stripe refusée. Utilisez uniquement le mode test.");
        }
        this.client = key.isBlank() ? null : StripeClient.builder().setApiKey(key)
            .setConnectTimeout(4000).setReadTimeout(10000).setMaxNetworkRetries(1).build();
        this.webhookSecret = webhookSecret;
        this.successUrl = successUrl;
        this.cancelUrl = cancelUrl;
        this.json = json;
    }

    public boolean isConfigured() { return client != null; }
    public boolean webhookConfigured() { return !webhookSecret.isBlank(); }

    private StripeClient client() {
        if (client == null) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
            "Le paiement Stripe en mode test n’est pas encore configuré.");
        return client;
    }

    public CheckoutPrice.DemoCurrency currency() { return currency; }

    public Session start(Invoice invoice, String previousSession) {
        var api = client();
        CheckoutPrice price = currency.quote(invoice.solde());
        var params = SessionCreateParams.builder()
            .setMode(SessionCreateParams.Mode.PAYMENT)
            .addAllowedPaymentMethodType(SessionCreateParams.AllowedPaymentMethodType.CARD)
            .setAdaptivePricing(SessionCreateParams.AdaptivePricing.builder().setEnabled(false).build())
            .setClientReferenceId(invoice.numero())
            .putMetadata("facture_id", Long.toString(invoice.id()))
            .setSuccessUrl(successUrl).setCancelUrl(cancelUrl)
            .addLineItem(LineItem.builder().setQuantity(1L)
                .setPriceData(LineItem.PriceData.builder().setCurrency(price.currency()).setUnitAmount(price.minorUnits())
                    .setProductData(LineItem.PriceData.ProductData.builder()
                        .setName("DriveAway · Facture " + invoice.numero()).build()).build()).build())
            .build();
        // A retry after a lost API response must recover the same session.
        var options = RequestOptions.builder().setIdempotencyKey(
            "driveaway:" + invoice.numero() + ":" + price.currency() + ":" + price.minorUnits() + ":" + previousSession).build();
        try {
            Session session = api.v1().checkout().sessions().create(params, options);
            validate(session, invoice, session.getId(), invoice.solde(), price);
            return session;
        } catch (StripeException ex) {
            if ("currency_not_supported".equals(ex.getCode()) ||
                    (ex instanceof InvalidRequestException invalid && invalid.getParam() != null
                        && invalid.getParam().contains("currency"))) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Ce compte Stripe ne permet pas ce règlement en " + currency + ". Aucun paiement enregistré.");
            }
            throw unavailable();
        }
    }

    public Session retrieve(StripeCheckout checkout, Invoice invoice, boolean cancel) {
        var sessions = client().v1().checkout().sessions();
        try {
            Session session = sessions.retrieve(checkout.sessionId());
            validate(session, invoice, checkout.sessionId(), checkout.amount(), checkout.price());
            if (cancel && "open".equals(session.getStatus())) {
                try {
                    sessions.expire(checkout.sessionId());
                } catch (StripeException ex) {
                    // A completion may have won the race with expiration.
                    if (!Integer.valueOf(400).equals(ex.getStatusCode())) throw ex;
                }
                session = sessions.retrieve(checkout.sessionId());
                validate(session, invoice, checkout.sessionId(), checkout.amount(), checkout.price());
                if ("open".equals(session.getStatus())) throw unavailable();
            }
            return session;
        } catch (StripeException ex) {
            throw unavailable();
        }
    }

    static void validate(Session session, Invoice invoice, String id, BigDecimal amount, CheckoutPrice price) {
        if (id == null || !id.startsWith("cs_test_") || !id.equals(session.getId())
                || !Boolean.FALSE.equals(session.getLivemode()) || !"payment".equals(session.getMode())
                || !invoice.numero().equals(session.getClientReferenceId()) || session.getMetadata() == null
                || !Long.toString(invoice.id()).equals(session.getMetadata().get("facture_id"))
                || !price.currency().equals(session.getCurrency()) || session.getAmountTotal() == null
                || session.getAmountTotal() != price.minorUnits() || amount.compareTo(invoice.solde()) != 0) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                "Les données Stripe ne correspondent pas au solde de cette facture.");
        }
    }

    public String checkoutUrl(Session session) {
        if (!"open".equals(session.getStatus()) || session.getUrl() == null) throw unavailable();
        URI uri = URI.create(session.getUrl());
        if (!"https".equals(uri.getScheme()) || !"checkout.stripe.com".equals(uri.getHost())
                || uri.getUserInfo() != null || uri.getPort() != -1) throw unavailable();
        return session.getUrl();
    }

    public String verifiedSession(byte[] payload, String signature) {
        if (!webhookConfigured()) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
            "Le webhook Stripe n’est pas configuré.");
        try {
            String raw = new String(payload, StandardCharsets.UTF_8);
            if (!Webhook.Signature.verifyHeader(raw, signature, webhookSecret, 300)) {
                throw new IllegalArgumentException();
            }
            JsonNode event = json.readTree(raw);
            if (!event.path("livemode").isBoolean() || event.path("livemode").asBoolean()) {
                throw new IllegalArgumentException();
            }
            if (!EVENTS.contains(event.path("type").asText())) return null;
            JsonNode object = event.path("data").path("object");
            String session = object.path("id").asText();
            if (!"checkout.session".equals(object.path("object").asText()) || !session.startsWith("cs_test_")) {
                throw new IllegalArgumentException();
            }
            return session;
        } catch (StripeException | IOException | RuntimeException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Événement Stripe invalide.");
        }
    }

    private static ResponseStatusException unavailable() {
        return new ResponseStatusException(HttpStatus.BAD_GATEWAY,
            "Stripe n’a pas pu confirmer l’opération. Vérifiez le paiement avant de réessayer.");
    }
}
