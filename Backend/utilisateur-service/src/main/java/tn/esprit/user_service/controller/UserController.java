package tn.esprit.user_service.controller;

import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import tn.esprit.user_service.dto.CaptchaChallengeResponse;
import tn.esprit.user_service.dto.CaptchaVerifyRequest;
import tn.esprit.user_service.dto.ChatbotRequest;
import tn.esprit.user_service.dto.ChatbotResponse;
import tn.esprit.user_service.entity.User;
import tn.esprit.user_service.service.CaptchaService;
import tn.esprit.user_service.service.EmailNotificationService;
import tn.esprit.user_service.service.UserChatbotService;
import tn.esprit.user_service.service.UserService;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/users")
public class UserController {

    private final UserService userService;
    private final CaptchaService captchaService;
    private final UserChatbotService userChatbotService;
    private final EmailNotificationService emailNotificationService;

    public UserController(UserService userService,
                          CaptchaService captchaService,
                          UserChatbotService userChatbotService,
                          EmailNotificationService emailNotificationService) {
        this.userService = userService;
        this.captchaService = captchaService;
        this.userChatbotService = userChatbotService;
        this.emailNotificationService = emailNotificationService;
    }


    // CREATE
    @PostMapping
    public User ajouter(@Valid @RequestBody User user) {
        return userService.ajouterUser(user);
    }

    // READ ALL
    @GetMapping
    public List<User> afficherTous() {
        return userService.afficherUsers();
    }

    // READ ONE
    @GetMapping("/{id}")
    public User afficher(@PathVariable Long id) {
        return userService.afficherUser(id);
    }

    // UPDATE
    @PutMapping("/{id}")
    public User modifier(@PathVariable Long id,
                         @Valid @RequestBody User user) {
        return userService.modifierUser(id, user);
    }

    // DELETE
    @DeleteMapping("/{id}")
    public void supprimer(@PathVariable Long id) {
        userService.supprimerUser(id);
    }

    // METIER : BLOCK
    @PutMapping("/{id}/bloquer")
    public User bloquer(@PathVariable Long id) {
        return userService.bloquerUser(id);
    }

    // METIER : ACTIVATE
    @PutMapping("/{id}/activer")
    public User activer(@PathVariable Long id) {
        return userService.activerUser(id);
    }

    // SEARCH BY NOM OR EMAIL
    @GetMapping("/search")
    public List<User> rechercher(@RequestParam(required = false) String nom,
                                 @RequestParam(required = false) String email) {
        if (nom != null && !nom.isBlank()) {
            return userService.rechercherParNom(nom);
        }
        if (email != null && !email.isBlank()) {
            return userService.rechercherParEmail(email);
        }
        return userService.afficherUsers();
    }

    // KEYCLOAK LOOKUP
    @GetMapping("/keycloak/{keycloakId}")
    public ResponseEntity<User> getUserByKeycloakId(@PathVariable String keycloakId) {
        return ResponseEntity.ok(userService.afficherUserParKeycloakId(keycloakId));
    }

    // 1. CAPTCHA
    @GetMapping("/captcha/generate")
    public CaptchaChallengeResponse generateCaptcha() {
        return captchaService.genererCaptcha();
    }

    @PostMapping("/captcha/verify")
    public Map<String, Object> verifyCaptcha(@RequestBody CaptchaVerifyRequest request) {
        boolean valid = captchaService.verifierCaptcha(request.getCaptchaId(), request.getAnswer());
        return Map.of("valid", valid);
    }

    // 2. CHATBOT
    @PostMapping("/chatbot/ask")
    public ChatbotResponse askChatbot(@RequestBody ChatbotRequest request) {
        return userChatbotService.repondre(request.getUserId(), request.getMessage());
    }

    // 3. MAILING
    @PostMapping("/{id}/send-email")
    public Map<String, Object> sendEmailToUser(@PathVariable Long id, @RequestBody Map<String, String> payload) {
        User user = userService.afficherUser(id);
        String subject = payload.getOrDefault("subject", "Notification DriveAway");
        String body = payload.getOrDefault("body", "Bonjour " + user.getPrenom() + ", ceci est un message de DriveAway.");
        boolean sent = emailNotificationService.envoyerEmail(user.getEmail(), subject, body);
        return Map.of("sent", sent, "recipient", user.getEmail());
    }

    @PostMapping("/google-login-email")
    public Map<String, Object> sendGoogleLoginEmail(@RequestBody Map<String, String> payload) {
        String email = payload == null ? null : payload.get("email");
        if (email == null || email.isBlank()) {
            return Map.of("sent", false);
        }
        List<User> matches = userService.rechercherParEmail(email.trim().toLowerCase());
        if (matches.isEmpty()) {
            return Map.of("sent", false, "recipient", email);
        }
        User user = matches.get(0);
        boolean sent = emailNotificationService.envoyerEmailConnexionGoogle(user);
        return Map.of("sent", sent, "recipient", user.getEmail());
    }

}
