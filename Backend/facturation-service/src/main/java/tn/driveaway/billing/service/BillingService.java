package tn.driveaway.billing.service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;
import tn.driveaway.billing.client.KonnectClient;
import tn.driveaway.billing.messaging.PaiementProducer;
import tn.driveaway.billing.model.Advance;
import tn.driveaway.billing.model.CashPayment;
import tn.driveaway.billing.model.Checkout;
import tn.driveaway.billing.model.Deposit;
import tn.driveaway.billing.model.Input;
import tn.driveaway.billing.model.Invoice;
import tn.driveaway.billing.model.Payment;
import tn.driveaway.billing.model.Stats;
import tn.driveaway.billing.model.Vehicle;
import tn.driveaway.billing.repository.BillingRepository;

@Service
public class BillingService {
    private final BillingRepository repository;
    private final VehicleCatalogue catalogue;
    private final KonnectClient konnect;
    private final PaiementProducer paiementProducer;

    BillingService(BillingRepository repository, VehicleCatalogue catalogue, KonnectClient konnect, PaiementProducer paiementProducer) {
        this.repository = repository;
        this.catalogue = catalogue;
        this.konnect = konnect;
        this.paiementProducer = paiementProducer;
    }

    public List<Invoice> list(String search) {
        return repository.list(search);
    }

    public Stats stats() {
        return repository.stats();
    }

    public Invoice get(long id) {
        return repository.findInvoice(id)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Facture introuvable."));
    }

    public List<Advance> advances() {
        return repository.advances();
    }

    public Advance getAdvance(long id) {
        return repository.findAdvance(id)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Caution introuvable."));
    }

    @Transactional
    public Advance register(Deposit input) {
        Vehicle vehicle = catalogue.vehicle(input.vehicule());
        long id = repository.insertAdvance(vehicle.modele(), input.montant(), now());
        return getAdvance(id);
    }

    private void applyAdvance(long factureId, Long advanceId, Vehicle vehicle, BigDecimal total) {
        if (advanceId == null) return;
        Advance advance = getAdvance(advanceId);
        if (advance.factureId() != null) throw conflict("Cette caution est déjà rattachée à une facture.");
        if (!advance.modele().equals(vehicle.modele())) throw conflict("Cette caution correspond à un autre modèle.");
        if (advance.montant().compareTo(total) > 0) throw conflict("La caution dépasse le total de la facture.");
        long paymentId = recordPayment(factureId, advance.montant(), "CAUTION", null, "CONFIRME");
        if (!repository.attachAdvance(advanceId, paymentId)) throw conflict("Cette caution vient d’être utilisée.");
        repository.insertDeposit(paymentId, advance.montant(), advance.date());
        reduceBalance(factureId, advance.montant());
    }

    @Transactional
    public Invoice create(Input input) {
        Vehicle vehicle = catalogue.vehicleWithRate(input.vehicule());
        int days = rentalDays(input);
        BigDecimal total = BigDecimal.valueOf((long) vehicle.prix() * days);
        String numero = "DA-" + UUID.randomUUID().toString().toUpperCase(Locale.ROOT);
        long id = repository.insertInvoice(numero, input.email(), vehicle.modele(), now(), days, vehicle.prix(), total);
        repository.saveDates(id, input.depart(), input.retour());
        applyAdvance(id, input.cautionId(), vehicle, total);
        return get(id);
    }

    @Transactional
    public Invoice update(long id, Input input) {
        Invoice current = lock(id);
        editable(current);
        Vehicle vehicle = catalogue.vehicleWithRate(input.vehicule());
        int days = rentalDays(input);
        BigDecimal total = BigDecimal.valueOf((long) vehicle.prix() * days);
        repository.updateInvoice(id, input.email(), vehicle.modele(), days, vehicle.prix(), total);
        repository.saveDates(id, input.depart(), input.retour());
        applyAdvance(id, input.cautionId(), vehicle, total);
        return get(id);
    }

    private static int rentalDays(Input input) {
        if (input.depart() == null && input.retour() == null && input.jours() != null) return input.jours();
        if (input.depart() != null && input.retour() != null) {
            long days = ChronoUnit.DAYS.between(input.depart(), input.retour());
            if (days >= 1 && days <= 365 && input.depart().getYear() >= 1000 && input.retour().getYear() <= 9999) {
                return (int) days;
            }
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
            "Choisissez des dates de location comprises entre 1 et 365 jours.");
    }

    @Transactional
    public void delete(long id) {
        editable(lock(id));
        repository.deleteInvoice(id);
    }

    @Transactional
    public Checkout checkout(long id) {
        Invoice invoice = lock(id);
        List<Payment> pending = repository.pending(id);
        if (!pending.isEmpty()) {
            Payment previous = pending.get(0);
            KonnectClient.Details details = konnect.details(previous.reference());
            settle(previous, details, invoice.numero());
            if (!details.completed() && !details.expired()) {
                return new Checkout(konnect.checkoutUrl(details.link()));
            }
            if (details.completed()) return new Checkout(null);
        }
        BigDecimal amount = invoice.solde();
        if (amount.signum() <= 0) throw conflict("La facture est déjà réglée.");
        KonnectClient.Session session = konnect.start(invoice, amount);
        recordPayment(id, amount, "KONNECT", session.reference(), "EN_ATTENTE");
        return new Checkout(session.url());
    }

    @Transactional
    public Invoice receiveCash(long id, CashPayment payment) {
        Invoice invoice = lock(id);
        String reference = payment.reference().toString();
        List<BigDecimal> recorded = repository.recordedCashAmounts(id, reference);
        BigDecimal amount = payment.montant();
        if (!recorded.isEmpty()) {
            if (recorded.get(0).compareTo(amount) != 0) throw conflict("Cette référence correspond à un autre montant.");
            return invoice;
        }
        if (!repository.pending(id).isEmpty()) {
            throw conflict("Un paiement Konnect est en cours. Vérifiez son statut avant d’enregistrer des espèces.");
        }
        if (amount.compareTo(invoice.solde()) > 0) {
            throw conflict("Le montant reçu dépasse le solde de la facture.");
        }
        recordPayment(id, amount, "ESPECES", reference, "CONFIRME");
        reduceBalance(id, amount);
        notifyAfterCommit(invoice.numero());
        return get(id);
    }

    @Transactional
    public Invoice refresh(long id) {
        Invoice invoice = lock(id);
        for (Payment payment : repository.pending(id)) {
            settle(payment, konnect.details(payment.reference()), invoice.numero());
        }
        return get(id);
    }

    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public void notice(String reference) {
        if (!reference.matches("[a-zA-Z0-9_-]{1,100}")) return;
        List<Payment> matching = repository.findKonnectPayments(reference);
        if (matching.isEmpty()) return;
        long id = matching.get(0).factureId();
        Invoice invoice = lock(id);
        for (Payment payment : repository.pending(id)) {
            if (payment.reference().equals(reference)) settle(payment, konnect.details(reference), invoice.numero());
        }
    }

    Invoice lock(long id) {
        if (!repository.lockInvoice(id)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Facture introuvable.");
        }
        return get(id);
    }

    void emailStatus(long id, String status) {
        repository.emailStatus(id, status);
    }

    List<Long> queuedEmails() {
        return repository.queuedEmails();
    }

    private void settle(Payment payment, KonnectClient.Details details, String numero) {
        if (details.completed()) {
            if (!"TND".equals(details.token()) || details.amount() != KonnectClient.millimes(payment.montant())
                    || details.reached() != details.amount() || !details.successfulTransaction()) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Paiement Konnect incohérent.");
            }
            repository.confirmPayment(payment.id(), now());
            reduceBalance(payment.factureId(), payment.montant());
            notifyAfterCommit(numero);
        } else if (details.expired()) {
            repository.expirePayment(payment.id());
        }
    }

    private void notifyAfterCommit(String numero) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                paiementProducer.envoyerNotification("Nouveau paiement effectué pour la facture N° " + numero);
            }
        });
    }

    private void editable(Invoice invoice) {
        if (invoice.operations() > 0) throw conflict("La facture possède un paiement ou une caution.");
    }

    private long recordPayment(long id, BigDecimal amount, String mode, String ref, String status) {
        return repository.insertPayment(id, amount, now(), mode, ref, status);
    }

    private void reduceBalance(long id, BigDecimal amount) {
        if (!repository.reduceBalance(id, amount)) throw conflict("Le solde a changé.");
    }

    private static LocalDateTime now() {
        return LocalDateTime.now(ZoneId.of("Africa/Tunis"));
    }

    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }
}
