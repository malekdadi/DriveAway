package tn.driveaway.billing.service;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import tn.driveaway.billing.model.CheckoutPrice.DemoCurrency;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HexFormat;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

class StripePaymentServiceTest {
    private final String secret = "whsec_" + UUID.randomUUID();
    private final StripePaymentService stripe = new StripePaymentService("", "", secret,
        "http://localhost:4200/facturation?stripe=success", "http://localhost:4200/facturation?stripe=cancel",
        DemoCurrency.TND, new ObjectMapper());

    @Test
    void convertsTndWithoutRoundingOrChargingMore() {
        assertEquals(105000, DemoCurrency.TND.quote(new BigDecimal("105.00")).minorUnits());
        assertEquals(105010, DemoCurrency.TND.quote(new BigDecimal("105.01")).minorUnits());
        for (String value : new String[]{"0", "-1", "0.001", "100000.00"}) {
            assertThrows(ResponseStatusException.class, () -> DemoCurrency.TND.quote(new BigDecimal(value)).minorUnits());
        }
    }

    @Test
    void convertsOnlyTheSandboxAmountAndRoundsDownToCents() {
        assertEquals(3000L, DemoCurrency.EUR.quote(new BigDecimal("105.00")).minorUnits());
        assertEquals(56142L, DemoCurrency.EUR.quote(new BigDecimal("1965.00")).minorUnits());
        assertEquals(3500L, DemoCurrency.USD.quote(new BigDecimal("105.00")).minorUnits());
        assertThrows(ResponseStatusException.class, () -> DemoCurrency.EUR.quote(new BigDecimal("0.01")));
    }

    @Test
    void rejectsNonTestCredentialsBeforeAnyHttpRequest() {
        assertThrows(IllegalArgumentException.class, () -> new StripePaymentService(
            "sk_live_" + UUID.randomUUID(), "", "", "", "", DemoCurrency.TND, new ObjectMapper()));
        assertThrows(IllegalArgumentException.class, () -> new StripePaymentService(
            "", "pk_live_" + UUID.randomUUID(), "", "", "", DemoCurrency.TND, new ObjectMapper()));
    }

    @Test
    void requiresExactSignedBodyRecentTimestampAndTestMode() throws Exception {
        long now = Instant.now().getEpochSecond();
        String payload = """
            {"type":"checkout.session.expired","livemode":false,
             "data":{"object":{"object":"checkout.session","id":"cs_test_expired"}}}
            """;
        byte[] raw = payload.getBytes(StandardCharsets.UTF_8);
        String signed = sign(payload, now);
        assertEquals("cs_test_expired", stripe.verifiedSession(raw, signed));
        assertThrows(ResponseStatusException.class, () -> stripe.verifiedSession(raw, "t=0,v1=invalid"));
        assertThrows(ResponseStatusException.class, () -> stripe.verifiedSession(raw, sign(payload, now - 600)));
        assertThrows(ResponseStatusException.class, () -> stripe.verifiedSession(
            payload.strip().getBytes(StandardCharsets.UTF_8), signed));
        String live = payload.replace("false", "true");
        assertThrows(ResponseStatusException.class, () -> stripe.verifiedSession(
            live.getBytes(StandardCharsets.UTF_8), sign(live, now)));
    }

    private String sign(String body, long seconds) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        byte[] bytes = mac.doFinal((seconds + "." + body).getBytes(StandardCharsets.UTF_8));
        return "t=" + seconds + ",v1=" + HexFormat.of().formatHex(bytes);
    }
}
