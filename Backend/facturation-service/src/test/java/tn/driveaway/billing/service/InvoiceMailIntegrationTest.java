package tn.driveaway.billing.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.stripe.model.checkout.Session;
import jakarta.mail.BodyPart;
import jakarta.mail.Multipart;
import jakarta.mail.internet.MimeMessage;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import tn.driveaway.billing.messaging.PaiementProducer;
import tn.driveaway.billing.model.CheckoutPrice;
import tn.driveaway.billing.repository.BillingRepository;

@SpringBootTest(properties = {
    "eureka.client.enabled=false", "driveaway.mail.delay=3600000",
    "driveaway.mail.stripe-only=true", "driveaway.mail.from=billing@example.invalid",
    "spring.mail.properties.mail.smtp.auth=false",
    "spring.datasource.url=jdbc:h2:mem:mailtest;MODE=MySQL;DATABASE_TO_LOWER=TRUE",
    "spring.datasource.username=sa", "spring.datasource.password="
})
class InvoiceMailIntegrationTest {
    @Autowired BillingRepository repository;
    @Autowired BillingService billing;
    @Autowired InvoiceDocuments documents;
    @MockBean StripePaymentService stripe;
    @MockBean JavaMailSender mail;
    @MockBean PaiementProducer notifications;

    private long invoice(String accountEmail) {
        return repository.insertInvoice("DA-" + UUID.randomUUID(), "client@example.invalid", "payer-id", accountEmail,
            "Clio", LocalDateTime.now(), 1, 145, new BigDecimal("145.00"));
    }

    private long checkout(String sessionId, String status, String payment) {
        return checkout(sessionId, status, payment, "CLIENT@example.invalid");
    }

    private long checkout(String sessionId, String status, String payment, String accountEmail) {
        long id = invoice(accountEmail);
        repository.openCheckout(id, sessionId, billing.get(id).solde(), new CheckoutPrice("eur", 4142));
        var session = new Session();
        session.setStatus(status);
        session.setPaymentStatus(payment);
        session.setPaymentIntent("pi_" + UUID.randomUUID());
        when(stripe.retrieve(any(), any(), eq(false))).thenReturn(session);
        when(mail.createMimeMessage()).thenAnswer(call -> new JavaMailSenderImpl().createMimeMessage());
        billing.notice(sessionId);
        return id;
    }

    @Test
    void sendsOnePaidPdfToTheInvoiceAddressEvenWhenStripeRepeatsTheEvent() throws Exception {
        long old = invoice(null);
        repository.reduceBalance(old, billing.get(old).solde(), "A_ENVOYER");
        long id = checkout("cs_test_paid", "complete", "paid");
        assertEquals("A_ENVOYER_STRIPE", billing.get(id).emailStatut());
        documents.sendPaidInvoices();
        billing.notice("cs_test_paid");
        documents.sendPaidInvoices();
        var sent = ArgumentCaptor.forClass(MimeMessage.class);
        verify(mail, times(1)).send(sent.capture());
        var message = sent.getValue();
        assertEquals(1, message.getAllRecipients().length);
        assertEquals("client@example.invalid", message.getAllRecipients()[0].toString());
        assertEquals("billing@example.invalid", message.getFrom()[0].toString());
        BodyPart pdf = ((Multipart) message.getContent()).getBodyPart(1);
        assertEquals(billing.get(id).numero() + ".pdf", pdf.getFileName());
        try (var doc = Loader.loadPDF(pdf.getInputStream().readAllBytes())) {
            String text = new PDFTextStripper().getText(doc);
            assertTrue(text.contains(billing.get(id).numero()));
            assertTrue(text.contains("Reste à payer : 0.00 DT"));
        }
        assertEquals("ENVOYE", billing.get(id).emailStatut());
        assertEquals("A_ENVOYER", billing.get(old).emailStatut());
    }

    @Test
    void sendsSeparateIdenticalPdfsToClientAndAccountOnce() throws Exception {
        long id = checkout("cs_test_two", "complete", "paid", "payer@example.invalid");
        documents.sendPaidInvoices();
        billing.notice("cs_test_two");
        documents.sendPaidInvoices();
        var sent = ArgumentCaptor.forClass(MimeMessage.class);
        verify(mail, times(2)).send(sent.capture());
        var client = sent.getAllValues().get(0);
        var owner = sent.getAllValues().get(1);
        assertEquals(1, client.getAllRecipients().length);
        assertEquals(1, owner.getAllRecipients().length);
        assertEquals("client@example.invalid", client.getAllRecipients()[0].toString());
        assertEquals("payer@example.invalid", owner.getAllRecipients()[0].toString());
        assertArrayEquals(((Multipart) client.getContent()).getBodyPart(1).getInputStream().readAllBytes(),
            ((Multipart) owner.getContent()).getBodyPart(1).getInputStream().readAllBytes());
        assertEquals("ENVOYE", billing.get(id).emailStatut());
    }

    @Test
    void stillSendsAccountCopyWhenClientDeliveryFails() {
        long id = checkout("cs_test_partial", "complete", "paid", "payer@example.invalid");
        doThrow(new MailSendException("offline")).doNothing().when(mail).send(any(MimeMessage.class));
        documents.sendPaidInvoices();
        verify(mail, times(2)).send(any(MimeMessage.class));
        assertEquals("ECHEC_CLIENT", billing.get(id).emailStatut());
    }

    @Test
    void skipsExpiredAndUnpaidSessions() {
        checkout("cs_test_expired", "expired", "unpaid");
        checkout("cs_test_unpaid", "complete", "unpaid");
        documents.sendPaidInvoices();
        verify(mail, never()).send(any(MimeMessage.class));
    }

    @Test
    void mailFailureDoesNotUndoPayment() {
        long id = checkout("cs_test_failure", "complete", "paid");
        doThrow(new MailSendException("offline")).when(mail).send(any(MimeMessage.class));
        documents.sendPaidInvoices();
        assertEquals("ECHEC", billing.get(id).emailStatut());
        assertEquals(0, billing.get(id).solde().signum());
    }
}
