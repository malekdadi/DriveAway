package tn.driveaway.billing.controller;

import java.io.IOException;
import java.util.List;
import jakarta.validation.Valid;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import tn.driveaway.billing.client.KonnectClient;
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
    private final KonnectClient konnect;

    BillingController(BillingService billing, VehicleCatalogue catalogue, InvoiceDocuments documents, KonnectClient konnect) {
        this.billing = billing;
        this.catalogue = catalogue;
        this.documents = documents;
        this.konnect = konnect;
    }

    record PaymentAvailability(boolean konnectConfigured, boolean mailConfigured) {}

    @GetMapping("/paiements/disponibilite")
    PaymentAvailability paymentAvailability() { return new PaymentAvailability(konnect.isConfigured(), documents.hasSender()); }

    @GetMapping("/factures/vehicules/local")
    List<Vehicle> legacyVehicles() { return catalogue.localVehicles(); }

    @GetMapping("/factures/vehicules")
    List<Vehicle> vehicles() { return catalogue.vehicles(); }

    @GetMapping("/factures")
    List<Invoice> list(@RequestParam(defaultValue = "") String q) { return billing.list(q); }

    @GetMapping("/factures/stats")
    Stats stats() { return billing.stats(); }

    @GetMapping("/factures/{id}")
    Invoice get(@PathVariable long id) { return billing.get(id); }

    @PostMapping("/factures")
    @ResponseStatus(HttpStatus.CREATED)
    Invoice create(@Valid @RequestBody Input input) { return billing.create(input); }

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
    Checkout checkout(@PathVariable long id) { return billing.checkout(id); }

    @PostMapping("/factures/{id}/paiements/especes")
    Invoice receiveCash(@PathVariable long id, @Valid @RequestBody CashPayment payment) {
        return billing.receiveCash(id, payment);
    }

    @PostMapping("/factures/{id}/paiements/verifier")
    Invoice refresh(@PathVariable long id) { return billing.refresh(id); }

    @GetMapping("/konnect/webhook")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void webhook(@RequestParam("payment_ref") String reference) { billing.notice(reference); }

    @GetMapping("/factures/{id}/pdf")
    ResponseEntity<byte[]> pdf(@PathVariable long id) throws IOException {
        var invoice = billing.get(id);
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF)
            .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                .filename(invoice.numero() + ".pdf").build().toString())
            .body(documents.pdf(invoice));
    }

}
