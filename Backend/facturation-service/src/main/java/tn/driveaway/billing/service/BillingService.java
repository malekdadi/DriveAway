package tn.driveaway.billing.service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;
import com.stripe.model.checkout.Session;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Isolation;
import tn.driveaway.billing.client.ReservationClient;
import tn.driveaway.billing.messaging.PaiementProducer;
import tn.driveaway.billing.model.Advance;
import tn.driveaway.billing.model.CashPayment;
import tn.driveaway.billing.model.Checkout;
import tn.driveaway.billing.model.Deposit;
import tn.driveaway.billing.model.Input;
import tn.driveaway.billing.model.Invoice;
import tn.driveaway.billing.model.StripeCheckout;
import tn.driveaway.billing.model.Stats;
import tn.driveaway.billing.model.Vehicle;
import tn.driveaway.billing.repository.BillingRepository;

@Service
public class BillingService {
    private final BillingRepository repository;
    private final VehicleCatalogue catalogue;
    private final StripePaymentService stripe;
    private final PaiementProducer paiementProducer;
    private final InvoiceMailSettings mail;
    private final ReservationClient reservationClient;
    @Value("${app.security.enabled:true}")
    private boolean securityEnabled;

    BillingService(BillingRepository repository, VehicleCatalogue catalogue, StripePaymentService stripe,
                   PaiementProducer paiementProducer, InvoiceMailSettings mail) {
        this(repository, catalogue, stripe, paiementProducer, mail, null);
    }

    @Autowired
    BillingService(BillingRepository repository, VehicleCatalogue catalogue, StripePaymentService stripe,
                   PaiementProducer paiementProducer, InvoiceMailSettings mail,
                   ReservationClient reservationClient) {
        this.repository = repository;
        this.catalogue = catalogue;
        this.stripe = stripe;
        this.paiementProducer = paiementProducer;
        this.mail = mail;
        this.reservationClient = reservationClient;
    }

    // Only backoffice invoices and legacy rows use the recipient address for ownership.
    private record Account(String subject, String email) {
        boolean canAccess(Invoice invoice) {
            return subject == null || (invoice.compteClient() == null
                ? invoice.email().equalsIgnoreCase(email) : subject.equals(invoice.compteClient()));
        }
    }

    private Account account(Authentication user, boolean mine) {
        if (!securityEnabled || (!mine && user != null && user.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority())))) return new Account(null, null);
        if (user != null && user.getPrincipal() instanceof Jwt jwt
                && jwt.getSubject() != null && !jwt.getSubject().isBlank()) {
            return new Account(jwt.getSubject(), jwt.getClaimAsString("email"));
        }
        throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Compte client introuvable.");
    }

    public List<Invoice> list(String search, Authentication user, boolean mine) {
        Account viewer = account(user, mine);
        return repository.list(search, viewer.subject(), viewer.email()).stream().filter(viewer::canAccess).toList();
    }

    public Invoice getForUser(long id, Authentication user) {
        return checkAccess(get(id), user);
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
        reduceBalance(factureId, advance.montant(), false);
    }

    @Transactional
    public Invoice create(Input input, Authentication user, boolean mine) {
        Vehicle vehicle = catalogue.vehicleWithRate(input.vehicule());
        int days = rentalDays(input);
        BigDecimal total = resolveTotal(input, vehicle, days);
        String numero = "DA-" + UUID.randomUUID().toString().toUpperCase(Locale.ROOT);
        Account owner = account(user, mine);
        long id = repository.insertInvoice(numero, input.email(), owner.subject(), owner.email(),
            vehicle.modele(), now(), days, vehicle.prix(), total, input.reservationId());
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
        BigDecimal total = resolveTotal(input, vehicle, days);
        repository.updateInvoice(id, input.email(), vehicle.modele(), days, vehicle.prix(), total, input.reservationId());
        repository.saveDates(id, input.depart(), input.retour());
        applyAdvance(id, input.cautionId(), vehicle, total);
        return get(id);
    }

    private BigDecimal resolveTotal(Input input, Vehicle vehicle, int days) {
        if (input.reservationId() != null && reservationClient != null) {
            BigDecimal estimated = reservationClient.findById(input.reservationId())
                .map(ReservationClient.ReservationSummary::montantEstime)
                .filter(amount -> amount != null && amount.signum() > 0)
                .orElse(null);
            if (estimated != null) {
                return estimated;
            }
        }
        return BigDecimal.valueOf((long) vehicle.prix() * days);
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
    public Checkout checkout(long id, Authentication user) {
        if (user == null) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Connexion requise.");
        Invoice invoice = ownedInvoice(id, user);
        if (invoice.solde().signum() <= 0) throw conflict("La facture est déjà réglée.");
        if (repository.hasUnresolvedPayment(id)) {
            throw conflict("Un ancien règlement doit être vérifié par l’agence.");
        }
        StripeCheckout previous = repository.checkout(id).orElse(null);
        if (previous != null && previous.open()) {
            Session session = reconcile(invoice, previous, false);
            if ("complete".equals(session.getStatus()) && "paid".equals(session.getPaymentStatus())) {
                return new Checkout(null, previous.sessionId());
            }
            if (!"expired".equals(session.getStatus())) {
                return new Checkout(stripe.checkoutUrl(session), previous.sessionId());
            }
        }
        Session session = stripe.start(invoice, previous == null ? "initial" : previous.sessionId());
        String url = stripe.checkoutUrl(session);
        repository.openCheckout(id, session.getId(), invoice.solde(), stripe.currency().quote(invoice.solde()));
        return new Checkout(url, session.getId());
    }

    private Invoice ownedInvoice(long id, Authentication user) {
        return checkAccess(lock(id), user);
    }

    private Invoice checkAccess(Invoice invoice, Authentication user) {
        if (account(user, false).canAccess(invoice)) return invoice;
        throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Cette facture ne vous appartient pas.");
    }

    private void ensureNoCheckout(long id) {
        if (repository.checkout(id).filter(StripeCheckout::open).isPresent()) {
            throw conflict("Un règlement Stripe est en cours. Vérifiez-le ou annulez-le depuis Stripe Checkout.");
        }
    }

    @Transactional
    public Invoice receiveCash(long id, CashPayment payment, Authentication user) {
        Invoice invoice = ownedInvoice(id, user);
        String reference = payment.reference().toString();
        List<BigDecimal> recorded = repository.recordedCashAmounts(id, reference);
        BigDecimal amount = payment.montant();
        if (!recorded.isEmpty()) {
            if (recorded.get(0).compareTo(amount) != 0) throw conflict("Cette référence correspond à un autre montant.");
            return invoice;
        }
        ensureNoCheckout(id);
        if (repository.hasUnresolvedPayment(id)) {
            throw conflict("Un ancien règlement doit être vérifié par l’agence.");
        }
        if (amount.compareTo(invoice.solde()) > 0) {
            throw conflict("Le montant reçu dépasse le solde de la facture.");
        }
        recordPayment(id, amount, "ESPECES", reference, "CONFIRME");
        reduceBalance(id, amount, false);
        notifyAfterCommit(invoice.numero());
        return get(id);
    }

    public record Verification(Invoice facture, String etat) {}

    @Transactional
    public Verification refresh(long id, Authentication user, String sessionId, boolean cancel) {
        if (user == null) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Connexion requise.");
        Invoice invoice = ownedInvoice(id, user);
        StripeCheckout current = repository.checkout(id).orElse(null);
        if ((cancel || sessionId != null) && (current == null || !current.sessionId().equals(sessionId))) {
            throw conflict("Cette session Stripe ne correspond plus au règlement en cours.");
        }
        if (current == null) return new Verification(invoice, "NONE");
        if (current.open()) reconcile(invoice, current, cancel);
        return new Verification(get(id), repository.checkout(id).orElseThrow().state());
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void notice(String sessionId) {
        if (sessionId == null) return;
        repository.checkoutInvoice(sessionId).ifPresent(id -> {
            Invoice invoice = lock(id);
            repository.checkout(id).filter(StripeCheckout::open)
                .filter(c -> c.sessionId().equals(sessionId))
                .ifPresent(c -> reconcile(invoice, c, false));
        });
    }

    // The browser and webhook share the invoice row lock and the same terminal transition.
    private Session reconcile(Invoice invoice, StripeCheckout current, boolean cancel) {
        Session session = stripe.retrieve(current, invoice, cancel);
        if ("complete".equals(session.getStatus()) && "paid".equals(session.getPaymentStatus())) {
            String intent = session.getPaymentIntent();
            if (intent == null || !intent.startsWith("pi_") || intent.length() > 100
                    || !repository.closeCheckout(current.sessionId(), intent)) {
                throw conflict("Impossible de rapprocher le règlement Stripe.");
            }
            recordPayment(invoice.id(), current.amount(), "STRIPE", intent, "CONFIRME");
            reduceBalance(invoice.id(), current.amount(), true);
            notifyAfterCommit(invoice.numero());
        } else if ("expired".equals(session.getStatus()) && "unpaid".equals(session.getPaymentStatus())) {
            repository.closeCheckout(current.sessionId(), null);
        }
        return session;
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
        return repository.queuedEmails(mail.queue());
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
        ensureNoCheckout(invoice.id());
        if (invoice.operations() > 0) throw conflict("La facture possède un paiement ou une caution.");
    }

    private long recordPayment(long id, BigDecimal amount, String mode, String ref, String status) {
        return repository.insertPayment(id, amount, now(), mode, ref, status);
    }

    private void reduceBalance(long id, BigDecimal amount, boolean online) {
        if (!repository.reduceBalance(id, amount, mail.settledStatus(online))) throw conflict("Le solde a changé.");
    }

    private static LocalDateTime now() {
        return LocalDateTime.now(ZoneId.of("Africa/Tunis"));
    }

    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }
}
