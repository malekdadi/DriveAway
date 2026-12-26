package tn.driveaway.billing.controller;

import java.io.IOException;
import java.util.List;
import jakarta.validation.Valid;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.core.Authentication;
import tn.driveaway.billing.service.StripePaymentService;
import tn.driveaway.billing.model.Advance;
import tn.driveaway.billing.model.CashPayment;
import tn.driveaway.billing.model.Checkout;
import tn.driveaway.billing.model.Deposit;
import tn.driveaway.billing.model.Input;
import tn.driveaway.billing.model.Invoice;
import tn.driveaway.billing.model.Stats;
import tn.driveaway.billing.model.Vehicle;
import tn.driveaway.billing.service.BillingService;
import tn.driveaway.billing.service.InvoiceDocuments;
import tn.driveaway.billing.service.VehicleCatalogue;

@RestController
@RequestMapping("/api")
class BillingController {
    private final BillingService billing;
    private final VehicleCatalogue catalogue;
    private final InvoiceDocuments documents;
    private final StripePaymentService stripe;

    BillingController(BillingService billing, VehicleCatalogue catalogue, InvoiceDocuments documents, StripePaymentService stripe) {
        this.billing = billing;
        this.catalogue = catalogue;
        this.documents = documents;
        this.stripe = stripe;
    }

    record PaymentAvailability(boolean stripeConfigured, boolean webhookConfigured, boolean mailConfigured,
                               String testCurrency, java.math.BigDecimal dinarsPerUnit) {}

    @GetMapping("/paiements/disponibilite")
    PaymentAvailability paymentAvailability() { return new PaymentAvailability(stripe.isConfigured(), stripe.webhookConfigured(),
            documents.hasSender(), stripe.currency().name(), stripe.currency().dinarsPerUnit()); }

    @GetMapping("/factures/vehicules/local")
    List<Vehicle> legacyVehicles() { return catalogue.localVehicles(); }

    @GetMapping("/factures/vehicules")
    List<Vehicle> vehicles() { return catalogue.vehicles(); }

    @GetMapping("/factures")
    List<Invoice> list(@RequestParam(defaultValue = "") String q, @RequestParam(defaultValue = "false") boolean mine,
                       Authentication user) { return billing.list(q, user, mine); }

    @GetMapping("/factures/stats")
    Stats stats() { return billing.stats(); }

    @GetMapping("/factures/{id}")
    Invoice get(@PathVariable long id, Authentication user) { return billing.getForUser(id, user); }

    @PostMapping("/factures")
    @ResponseStatus(HttpStatus.CREATED)
    Invoice create(@Valid @RequestBody Input input, @RequestParam(defaultValue = "false") boolean mine,
                   Authentication user) { return billing.create(input, user, mine); }

    @PutMapping("/factures/{id}")
    Invoice update(@PathVariable long id, @Valid @RequestBody Input input) {
        return billing.update(id, input);
    }

    @DeleteMapping("/factures/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable long id) { billing.delete(id); }

    @GetMapping("/cautions")
    List<Advance> advances() { return billing.advances(); }

    @GetMapping("/cautions/{id}")
    Advance getAdvance(@PathVariable long id) { return billing.getAdvance(id); }

    @PostMapping("/cautions")
    @ResponseStatus(HttpStatus.CREATED)
    Advance register(@Valid @RequestBody Deposit deposit) { return billing.register(deposit); }


    @PostMapping("/factures/{id}/checkout")
    Checkout checkout(@PathVariable long id, Authentication user) { return billing.checkout(id, user); }

    @PostMapping("/factures/{id}/paiements/especes")
    Invoice receiveCash(@PathVariable long id, @Valid @RequestBody CashPayment payment, Authentication user) {
        return billing.receiveCash(id, payment, user);
    }

    @PostMapping("/factures/{id}/paiements/verifier")
    BillingService.Verification refresh(@PathVariable long id, Authentication user,
                                        @RequestParam(required = false) String sessionId) {
        return billing.refresh(id, user, sessionId, false);
    }

    @PostMapping("/factures/{id}/paiements/annuler")
    BillingService.Verification cancel(@PathVariable long id, Authentication user, @RequestParam String sessionId) {
        return billing.refresh(id, user, sessionId, true);
    }

    @PostMapping(value = "/stripe/webhook", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void webhook(@RequestHeader("Stripe-Signature") String signature, @RequestBody byte[] payload) {
        billing.notice(stripe.verifiedSession(payload, signature));
    }

    @GetMapping("/factures/{id}/pdf")
    ResponseEntity<byte[]> pdf(@PathVariable long id, Authentication user) throws IOException {
        var invoice = billing.getForUser(id, user);
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF)
            .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                .filename(invoice.numero() + ".pdf").build().toString())
            .body(documents.pdf(invoice));
    }

}
