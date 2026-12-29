package tn.driveaway.billing;

import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import tn.driveaway.billing.messaging.PaiementProducer;

@SpringBootTest(properties = {
    "eureka.client.enabled=false",
    "driveaway.mail.from=",
    "driveaway.mail.stripe-only=false",
    "driveaway.stripe.secret-key=",
    "driveaway.stripe.webhook-secret=",
    "spring.datasource.url=jdbc:h2:mem:billingtest;MODE=MySQL;DATABASE_TO_LOWER=TRUE",
    "spring.datasource.username=sa",
    "spring.datasource.password="
})
@AutoConfigureMockMvc
class BillingIntegrationTest {
    private static final AtomicInteger VEHICLE_STATUS = new AtomicInteger(200);
    private static final HttpServer VEHICLE_SERVER = startVehicleServer();
    private static final String CATALOGUE_PATH = "/api/factures/vehicules";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper json;

    @Autowired
    private tn.driveaway.billing.repository.BillingRepository repository;

    @MockBean
    private PaiementProducer notifications;

    @DynamicPropertySource
    static void discovery(DynamicPropertyRegistry properties) {
        properties.add("spring.cloud.discovery.client.simple.instances.vehicule-service[0].uri",
            () -> "http://127.0.0.1:" + VEHICLE_SERVER.getAddress().getPort());
    }

    @AfterAll
    static void stopVehicleServer() {
        VEHICLE_SERVER.stop(0);
    }

    @Test
    void settlesInvoiceWithDepositAndCashWithoutDuplicatingPayment() throws Exception {
        var clientJwt = jwt().authorities(new SimpleGrantedAuthority("ROLE_CLIENT"));
        var adminJwt = jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));

        byte[] deposit = mvc.perform(post("/api/cautions")
                .with(clientJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"vehicule":"clio","montant":40}
                    """))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsByteArray();
        long depositId = json.readTree(deposit).path("id").asLong();

        byte[] created = mvc.perform(post("/api/factures")
                .with(clientJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"email":"mvc@example.invalid","vehicule":"clio","jours":1,"cautionId":%d}
                    """.formatted(depositId)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.caution").value(40))
            .andExpect(jsonPath("$.solde").value(105))
            .andReturn().getResponse().getContentAsByteArray();
        var invoice = json.readTree(created);
        long id = invoice.path("id").asLong();
        String reference = UUID.randomUUID().toString();
        String payment = """
            {"montant":105,"reference":"%s"}
            """.formatted(reference);
        String url = "/api/factures/" + id;

        for (int attempt = 0; attempt < 2; attempt++) {
            mvc.perform(post(url + "/paiements/especes").with(clientJwt).contentType(MediaType.APPLICATION_JSON).content(payment))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.solde").value(0))
                .andExpect(jsonPath("$.operations").value(2))
                .andExpect(jsonPath("$.emailStatut").value("A_ENVOYER"));
        }
        verify(notifications).envoyerNotification("Nouveau paiement effectué pour la facture N° " + invoice.path("numero").asText());
        mvc.perform(get("/api/cautions/" + depositId).with(clientJwt))
            .andExpect(status().isOk()).andExpect(jsonPath("$.factureId").value(id));
        mvc.perform(get(url + "/pdf").with(clientJwt))
            .andExpect(status().isOk()).andExpect(content().contentType(MediaType.APPLICATION_PDF));
        mvc.perform(delete(url).with(adminJwt)).andExpect(status().isConflict());
    }

    @Test
    void exposesOpenApiAndSwaggerUi() throws Exception {
        mvc.perform(get("/v3/api-docs"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.servers[0].url").value("/"))
            .andExpect(jsonPath("$.paths['/api/factures/vehicules'].get").exists())
            .andExpect(jsonPath("$.paths['/api/factures/vehicules/local'].get").exists())
            .andExpect(jsonPath("$.paths['/api/vehicules']").doesNotExist());
        mvc.perform(get("/api/factures/vehicules/local"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(7));
        mvc.perform(get("/swagger-ui.html"))
            .andExpect(status().isFound())
            .andExpect(redirectedUrl("/swagger-ui/index.html"));
        mvc.perform(get("/swagger-ui/index.html")).andExpect(status().isOk());
    }

    @Test
    void billsRemoteVehiclesUsingConfiguredRates() throws Exception {
        var clientJwt = jwt().authorities(new SimpleGrantedAuthority("ROLE_CLIENT"));

        mvc.perform(get(CATALOGUE_PATH))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].id").value("vehicule-3008"))
            .andExpect(jsonPath("$[0].prix").value(145))
            .andExpect(jsonPath("$[1].id").value("vehicule-42"))
            .andExpect(jsonPath("$[1].prix").doesNotExist());

        mvc.perform(post("/api/factures").with(clientJwt).contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"email":"test@example.invalid","vehicule":"vehicule-3008","jours":2}
                """))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.modele").value("Renault Clio"))
            .andExpect(jsonPath("$.total").value(290));

        mvc.perform(post("/api/factures").with(clientJwt).contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"email":"test@example.invalid","vehicule":"vehicule-42","jours":2}
                """))
            .andExpect(status().isBadRequest());
    }

    @Test
    void enforcesKeycloakAdminAndClientRoles() throws Exception {
        var clientJwt = jwt().authorities(new SimpleGrantedAuthority("ROLE_CLIENT"));
        var adminJwt = jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));

        mvc.perform(get(CATALOGUE_PATH)).andExpect(status().isOk());
        mvc.perform(get("/api/factures")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/factures").with(clientJwt)).andExpect(status().isOk());
        mvc.perform(get("/api/factures/stats").with(clientJwt)).andExpect(status().isForbidden());
        mvc.perform(delete("/api/factures/999999").with(clientJwt)).andExpect(status().isForbidden());
        mvc.perform(get("/api/factures/stats").with(adminJwt)).andExpect(status().isOk());
    }

    @Test
    void fallsBackToLocalVehiclesWhenRemoteCatalogueFails() throws Exception {
        VEHICLE_STATUS.set(503);
        try {
            mvc.perform(get(CATALOGUE_PATH))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(7))
                .andExpect(jsonPath("$[0].id").value("clio"));
        } finally {
            VEHICLE_STATUS.set(200);
        }
    }

    @Test
    void rejectsForeignCheckoutAndNeverBooksAnUnconfiguredOrUnsignedPayment() throws Exception {
        var owner = jwt().jwt(t -> t.subject("owner-id").claim("email", "owner@example.invalid"))
            .authorities(new SimpleGrantedAuthority("ROLE_CLIENT"));
        var other = jwt().jwt(t -> t.subject("other-id").claim("email", "other@example.invalid"))
            .authorities(new SimpleGrantedAuthority("ROLE_CLIENT"));
        var response = mvc.perform(post("/api/factures").with(owner).contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"email":"other@example.invalid","vehicule":"clio","jours":1}
                """)).andExpect(status().isCreated()).andReturn().getResponse();
        String url = "/api/factures/" + json.readTree(response.getContentAsByteArray()).path("id").asLong();
        mvc.perform(get("/api/factures").param("mine", "true").with(owner))
            .andExpect(jsonPath("$.length()").value(1))
            .andExpect(jsonPath("$[0].email").value("other@example.invalid"))
            .andExpect(jsonPath("$[0].copieCompte").value(true))
            .andExpect(jsonPath("$[0].emailCompte").doesNotExist())
            .andExpect(jsonPath("$[0].compteClient").doesNotExist());
        mvc.perform(get("/api/factures").with(other)).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get(url + "/pdf").with(owner)).andExpect(status().isOk());
        mvc.perform(get(url + "/pdf").with(other)).andExpect(status().isForbidden());
        mvc.perform(get(url).with(other)).andExpect(status().isForbidden());
        mvc.perform(post(url + "/checkout").with(other)).andExpect(status().isForbidden());
        mvc.perform(post(url + "/checkout").with(owner)).andExpect(status().isServiceUnavailable());
        mvc.perform(post("/api/stripe/webhook").contentType(MediaType.APPLICATION_JSON).content("{}"))
            .andExpect(status().isBadRequest());
        mvc.perform(post(url + "/paiements/annuler").param("sessionId", "unrelated").with(owner))
            .andExpect(status().isConflict());
        mvc.perform(post(url + "/paiements/verifier").with(owner))
            .andExpect(status().isOk()).andExpect(jsonPath("$.etat").value("NONE"))
            .andExpect(jsonPath("$.facture.solde").value(145)).andExpect(jsonPath("$.facture.operations").value(0));
    }

    @Test
    void backofficeInvoicesStillBelongToTheRecipient() throws Exception {
        var admin = jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
        var client = jwt().jwt(t -> t.subject("legacy-id").claim("email", "LEGACY@example.invalid"))
            .authorities(new SimpleGrantedAuthority("ROLE_CLIENT"));
        var response = mvc.perform(post("/api/factures").with(admin).contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"email":"legacy@example.invalid","vehicule":"clio","jours":1}
                """)).andExpect(status().isCreated()).andReturn().getResponse();
        long id = json.readTree(response.getContentAsByteArray()).path("id").asLong();
        mvc.perform(get("/api/factures").with(client)).andExpect(jsonPath("$[0].id").value(id));
        mvc.perform(get("/api/factures/" + id).with(client)).andExpect(status().isOk());
    }

    @Test
    void anOpenCheckoutIsNotAPaymentAndProtectsTheRemainingBalance() throws Exception {
        var admin = jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
        var response = mvc.perform(post("/api/factures").with(admin).contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"email":"checkout@example.invalid","vehicule":"clio","jours":1}
                """)).andExpect(status().isCreated()).andReturn().getResponse();
        long id = json.readTree(response.getContentAsByteArray()).path("id").asLong();
        String url = "/api/factures/" + id;
        String session = "cs_test_" + UUID.randomUUID();
        repository.openCheckout(id, session, new java.math.BigDecimal("145.00"),
            new tn.driveaway.billing.model.CheckoutPrice("eur", 4142));
        org.junit.jupiter.api.Assertions.assertEquals(4142L, repository.checkout(id).orElseThrow().price().minorUnits());
        mvc.perform(get(url).with(admin)).andExpect(jsonPath("$.operations").value(0))
            .andExpect(jsonPath("$.solde").value(145));
        mvc.perform(post(url + "/paiements/especes").with(admin).contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"montant":145,"reference":"%s"}
                """.formatted(UUID.randomUUID()))).andExpect(status().isConflict());
        mvc.perform(delete(url).with(admin)).andExpect(status().isConflict());
        org.junit.jupiter.api.Assertions.assertTrue(repository.closeCheckout(session, null));
        org.junit.jupiter.api.Assertions.assertFalse(repository.closeCheckout(session, null));
        mvc.perform(post(url + "/paiements/verifier").with(admin)).andExpect(status().isOk())
            .andExpect(jsonPath("$.etat").value("EXPIRED")).andExpect(jsonPath("$.facture.solde").value(145))
            .andExpect(jsonPath("$.facture.operations").value(0));
    }

    @Test
    void usesRemotePrixJournalierFromVehiculeServiceWhenPresent() throws Exception {
        mvc.perform(get(CATALOGUE_PATH))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[?(@.id == 'vehicule-77')].prix").value(org.hamcrest.Matchers.contains(333)));
    }

    private static HttpServer startVehicleServer() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/api/vehicules", exchange -> {
                try (exchange) {
                    int status = VEHICLE_STATUS.get();
                    if (status != 200) {
                        exchange.sendResponseHeaders(status, -1);
                        return;
                    }
                    byte[] body = """
                        [
                          {"idVehicule":3008,"marque":"Renault","modele":"Clio","immatriculation":"TEST-01"},
                          {"idVehicule":42,"marque":"Citroën","modele":"C3","immatriculation":"TEST-02"},
                          {"idVehicule":77,"marque":"Peugeot","modele":"208","immatriculation":"TEST-77","prixJournalier":333}
                        ]
                        """.getBytes(StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().set("Content-Type", "application/json");
                    exchange.sendResponseHeaders(200, body.length);
                    exchange.getResponseBody().write(body);
                }
            });
            server.start();
            return server;
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }
}
