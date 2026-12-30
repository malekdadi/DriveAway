package com.driveaway.gateway.controller;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.client.loadbalancer.reactive.ReactorLoadBalancerExchangeFilterFunction;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.reactive.function.BodyInserters;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.net.URI;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * In-app DriveAway registration endpoint backed by Keycloak Admin REST API (CLIENT role only)
 * and Wissal's utilisateur-service (POST /api/users), without enabling Keycloak's built-in signup UI.
 */
@RestController
@RequestMapping("/api/auth")
public class AuthRegistrationController {

    private static final Logger log = LoggerFactory.getLogger(AuthRegistrationController.class);

    private final WebClient plainClient;
    private final WebClient loadBalancedClient;

    @Value("${app.keycloak.base-url:http://localhost:8089}")
    private String keycloakBaseUrl;

    @Value("${app.keycloak.realm:driveaway}")
    private String realm;

    @Value("${app.keycloak.admin-user:admin}")
    private String adminUser;

    @Value("${app.keycloak.admin-password:admin}")
    private String adminPassword;

    public AuthRegistrationController(ReactorLoadBalancerExchangeFilterFunction lbFilter) {
        this.plainClient = WebClient.builder().build();
        this.loadBalancedClient = WebClient.builder().filter(lbFilter).build();
    }

    public record RegisterRequest(
            String nom,
            String prenom,
            String email,
            String password,
            String telephone,
            String adresse
    ) {}

    @PostMapping("/register")
    public Mono<ResponseEntity<Map<String, Object>>> register(@RequestBody RegisterRequest req) {
        if (req == null || isBlank(req.nom()) || isBlank(req.prenom()) || isBlank(req.email()) || isBlank(req.password())) {
            return Mono.just(error(HttpStatus.BAD_REQUEST, "Nom, prénom, e-mail et mot de passe sont obligatoires."));
        }
        String nom = req.nom().trim();
        String prenom = req.prenom().trim();
        if (!nom.matches("^[\\p{L}][\\p{L}\\s'\\-]{0,99}$") || !prenom.matches("^[\\p{L}][\\p{L}\\s'\\-]{0,99}$")) {
            return Mono.just(error(HttpStatus.BAD_REQUEST,
                    "Le nom et le prénom ne doivent contenir que des lettres, espaces, tirets ou apostrophes."));
        }
        String email = req.email().trim().toLowerCase();
        if (!email.matches("^[^@\\s]+@[^@\\s]+\\.[A-Za-z]{2,}$")) {
            return Mono.just(error(HttpStatus.BAD_REQUEST, "Format d'e-mail invalide."));
        }
        if (req.password().length() < 6) {
            return Mono.just(error(HttpStatus.BAD_REQUEST, "Le mot de passe doit contenir au moins 6 caractères."));
        }
        if (!isBlank(req.telephone()) && !req.telephone().trim().matches("^[0-9+\\s()-]{8,20}$")) {
            return Mono.just(error(HttpStatus.BAD_REQUEST, "Numéro de téléphone invalide."));
        }

        return fetchAdminToken()
                .flatMap(adminToken -> createKeycloakUser(adminToken, req, email)
                        .flatMap(keycloakId -> assignClientRole(adminToken, keycloakId)
                                .then(createBusinessUser(req, email, keycloakId))
                                .map(businessUser -> {
                                    Map<String, Object> body = new LinkedHashMap<>();
                                    body.put("keycloakId", keycloakId);
                                    body.put("email", email);
                                    body.put("role", "CLIENT");
                                    body.put("user", businessUser);
                                    return ResponseEntity.status(HttpStatus.CREATED).body(body);
                                })
                                .onErrorResume(ex -> {
                                    log.warn("Rollback Keycloak user {} after utilisateur-service error: {}", keycloakId, ex.getMessage());
                                    return deleteKeycloakUser(adminToken, keycloakId)
                                            .then(Mono.just(error(HttpStatus.BAD_GATEWAY,
                                                    "Impossible de créer le profil client dans utilisateur-service.")));
                                })))
                .onErrorResume(ConflictRegistrationException.class,
                        ex -> Mono.just(error(HttpStatus.CONFLICT, ex.getMessage())))
                .onErrorResume(ex -> {
                    log.error("Registration failed for {}: {}", email, ex.getMessage());
                    return Mono.just(error(HttpStatus.BAD_GATEWAY,
                            "Service d'inscription indisponible. Réessayez plus tard."));
                });
    }

    @SuppressWarnings("unchecked")
    private Mono<String> fetchAdminToken() {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "password");
        form.add("client_id", "admin-cli");
        form.add("username", adminUser);
        form.add("password", adminPassword);

        return plainClient.post()
                .uri(keycloakBaseUrl + "/realms/master/protocol/openid-connect/token")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(BodyInserters.fromFormData(form))
                .retrieve()
                .bodyToMono(Map.class)
                .map(map -> {
                    Object tok = map.get("access_token");
                    if (tok == null) {
                        throw new IllegalStateException("Keycloak admin token missing");
                    }
                    return tok.toString();
                });
    }

    private Mono<String> createKeycloakUser(String adminToken, RegisterRequest req, String email) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("username", email);
        payload.put("email", email);
        payload.put("firstName", req.prenom().trim());
        payload.put("lastName", req.nom().trim());
        payload.put("enabled", true);
        payload.put("emailVerified", true);
        payload.put("credentials", List.of(Map.of(
                "type", "password",
                "value", req.password(),
                "temporary", false
        )));

        return plainClient.post()
                .uri(keycloakBaseUrl + "/admin/realms/" + realm + "/users")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(payload)
                .exchangeToMono(response -> {
                    if (response.statusCode().value() == 201) {
                        URI location = response.headers().asHttpHeaders().getLocation();
                        if (location == null) {
                            return Mono.error(new IllegalStateException("Keycloak did not return user Location header"));
                        }
                        String path = location.getPath();
                        return Mono.just(path.substring(path.lastIndexOf('/') + 1));
                    }
                    if (response.statusCode().value() == 409) {
                        return Mono.error(new ConflictRegistrationException("Un compte existe déjà avec cet e-mail."));
                    }
                    return response.bodyToMono(String.class)
                            .defaultIfEmpty("")
                            .flatMap(body -> Mono.error(new IllegalStateException(
                                    "Keycloak user creation failed (" + response.statusCode().value() + "): " + body)));
                });
    }

    @SuppressWarnings("unchecked")
    private Mono<Void> assignClientRole(String adminToken, String keycloakId) {
        return plainClient.get()
                .uri(keycloakBaseUrl + "/admin/realms/" + realm + "/roles/CLIENT")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                .retrieve()
                .bodyToMono(Map.class)
                .flatMap(roleRep -> plainClient.post()
                        .uri(keycloakBaseUrl + "/admin/realms/" + realm + "/users/" + keycloakId + "/role-mappings/realm")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .bodyValue(List.of(roleRep))
                        .retrieve()
                        .toBodilessEntity()
                        .then());
    }

    private Mono<Void> deleteKeycloakUser(String adminToken, String keycloakId) {
        return plainClient.delete()
                .uri(keycloakBaseUrl + "/admin/realms/" + realm + "/users/" + keycloakId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                .retrieve()
                .toBodilessEntity()
                .onErrorResume(ex -> Mono.empty())
                .then();
    }

    @SuppressWarnings("unchecked")
    private Mono<Map<String, Object>> createBusinessUser(RegisterRequest req, String email, String keycloakId) {
        Map<String, Object> userPayload = new LinkedHashMap<>();
        userPayload.put("nom", req.nom().trim());
        userPayload.put("prenom", req.prenom().trim());
        userPayload.put("email", email);
        userPayload.put("telephone", req.telephone() == null ? "" : req.telephone().trim());
        userPayload.put("adresse", req.adresse() == null ? "" : req.adresse().trim());
        userPayload.put("role", "CLIENT");
        userPayload.put("keycloakId", keycloakId);

        return loadBalancedClient.post()
                .uri("http://UTILISATEUR-SERVICE/api/users")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(userPayload)
                .retrieve()
                .bodyToMono(Map.class)
                .map(map -> (Map<String, Object>) map);
    }

    private static ResponseEntity<Map<String, Object>> error(HttpStatus status, String message) {
        return ResponseEntity.status(status).body(Map.of("message", message));
    }

    private static boolean isBlank(String s) {
        return s == null || s.trim().isEmpty();
    }

    private static class ConflictRegistrationException extends RuntimeException {
        ConflictRegistrationException(String message) {
            super(message);
        }
    }
}
