package tn.esprit.user_service.service;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import tn.esprit.user_service.dto.CaptchaChallengeResponse;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

@Service
public class CaptchaService {

    private static final long TTL_SECONDS = 300; // 5 minutes

    private record CaptchaEntry(String expectedAnswer, Instant expiresAt) {}

    private final Map<String, CaptchaEntry> store = new ConcurrentHashMap<>();

    public CaptchaChallengeResponse genererCaptcha() {
        cleanExpired();
        int a = ThreadLocalRandom.current().nextInt(1, 15);
        int b = ThreadLocalRandom.current().nextInt(1, 15);
        String captchaId = UUID.randomUUID().toString();
        String question = "Combien font " + a + " + " + b + " ?";
        String answer = String.valueOf(a + b);

        store.put(captchaId, new CaptchaEntry(answer, Instant.now().plusSeconds(TTL_SECONDS)));
        return new CaptchaChallengeResponse(captchaId, question, TTL_SECONDS);
    }

    public boolean verifierCaptcha(String captchaId, String answer) {
        if (captchaId == null || answer == null) {
            return false;
        }
        CaptchaEntry entry = store.remove(captchaId); // one-time use
        if (entry == null || Instant.now().isAfter(entry.expiresAt())) {
            return false;
        }
        return entry.expectedAnswer().equals(answer.trim());
    }

    public void validerOuErreur(String captchaId, String answer) {
        if (!verifierCaptcha(captchaId, answer)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Captcha invalide ou expiré");
        }
    }

    private void cleanExpired() {
        Instant now = Instant.now();
        store.entrySet().removeIf(e -> now.isAfter(e.getValue().expiresAt()));
    }
}
