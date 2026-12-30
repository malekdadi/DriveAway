package com.driveaway.gateway.controller;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.client.loadbalancer.reactive.ReactorLoadBalancerExchangeFilterFunction;
import org.springframework.core.ParameterizedTypeReference;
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
import org.springframework.web.util.UriUtils;
import reactor.core.publisher.Mono;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Google OAuth2 sign-in endpoint backed by Google's userinfo API, Keycloak Admin REST API
 * (issuing real RS256 Keycloak JWTs accepted by the Gateway and all resource servers),
 * and utilisateur-service (enforcing BLOCKED status and creating CLIENT profiles).
 */
@RestController
@RequestMapping("/api/auth")
public class GoogleAuthController {

    private static final Logger log = LoggerFactory.getLogger(GoogleAuthController.class);
    private static final String GOOGLE_USERINFO_URL = "https://www.googleapis.com/oauth2/v3/userinfo";
    private static final String GOOGLE_GROUP_NAME = "google-oauth-users";
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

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

    @Value("${app.keycloak.frontend-client-id:driveaway-frontend}")
    private String frontendClientId;

    public GoogleAuthController(ReactorLoadBalancerExchangeFilterFunction lbFilter) {
        this.plainClient = WebClient.builder().build();
        this.loadBalancedClient = WebClient.builder().filter(lbFilter).build();
    }

    public record GoogleTokenRequest(String accessToken) {}

    private record GoogleProfile(String email, String prenom, String nom) {}

    private record KeycloakSessionTarget(String keycloakId, String username, String secret) {}

    @PostMapping("/google")
    public Mono<ResponseEntity<Map<String, Object>>> loginWithGoogle(
            @RequestBody(required = false) GoogleTokenRequest request) {
        if (request == null || isBlank(request.accessToken())) {
            return Mono.just(error(HttpStatus.BAD_REQUEST, "Token Google manquant."));
        }

        return fetchGoogleProfile(request.accessToken().trim())
                .flatMap(profile -> findBusinessUser(profile.email())
                        .flatMap(businessUsers -> {
                            Map<String, Object> existingBusinessUser = findExactEmail(businessUsers, profile.email());
                            if (existingBusinessUser != null) {
                                String statut = stringVal(existingBusinessUser.get("statut"));
                                if ("BLOCKED".equalsIgnoreCase(statut)) {
                                    return Mono.error(new ForbiddenAuthException(
                                            "Votre compte est bloqué. Contactez l'administration DriveAway."));
                                }
                                String businessRole = stringVal(existingBusinessUser.get("role"));
                                if ("ADMIN".equalsIgnoreCase(businessRole)) {
                                    return Mono.error(new ConflictAuthException(
                                            "Un compte administrateur existe déjà avec cet e-mail. Connectez-vous avec votre mot de passe."));
                                }
                            }

                            return fetchAdminToken()
                                    .flatMap(adminToken -> prepareKeycloakUser(adminToken, profile, existingBusinessUser != null)
                                            .flatMap(target -> exchangePasswordGrant(target.username(), target.secret())));
                        }))
                .onErrorResume(UnauthorizedAuthException.class,
                        ex -> Mono.just(error(HttpStatus.UNAUTHORIZED, ex.getMessage())))
                .onErrorResume(ForbiddenAuthException.class,
                        ex -> Mono.just(error(HttpStatus.FORBIDDEN, ex.getMessage())))
                .onErrorResume(ConflictAuthException.class,
                        ex -> Mono.just(error(HttpStatus.CONFLICT, ex.getMessage())))
                .onErrorResume(ex -> {
                    log.error("Google sign-in failed: {}", ex.getMessage());
                    return Mono.just(error(HttpStatus.BAD_GATEWAY,
                            "Service d'authentification Google indisponible. Réessayez plus tard."));
                });
    }

    private Mono<GoogleProfile> fetchGoogleProfile(String accessToken) {
        return plainClient.get()
                .uri(GOOGLE_USERINFO_URL)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                .retrieve()
                .bodyToMono(new ParameterizedTypeReference<Map<String, Object>>() {})
                .onErrorMap(ex -> new UnauthorizedAuthException("Token Google invalide."))
                .flatMap(profile -> {
                    String email = stringVal(profile.get("email")).toLowerCase();
                    Object verifiedObj = profile.get("email_verified");
                    boolean verified = Boolean.TRUE.equals(verifiedObj)
                            || "true".equalsIgnoreCase(String.valueOf(verifiedObj));
                    if (isBlank(email) || !verified) {
                        return Mono.error(new UnauthorizedAuthException("Adresse e-mail Google non vérifiée."));
                    }

                    String localPart = email.contains("@") ? email.substring(0, email.indexOf('@')) : email;
                    String prenom = sanitizePersonName(
                            firstNonBlank(stringVal(profile.get("given_name")),
                                    stringVal(profile.get("name")), localPart, "Client"),
                            "Client");
                    String nom = sanitizePersonName(
                            firstNonBlank(stringVal(profile.get("family_name")), "DriveAway"),
                            "DriveAway");

                    return Mono.just(new GoogleProfile(email, prenom, nom));
                });
    }

    private Mono<List<Map<String, Object>>> findBusinessUser(String email) {
        String encodedEmail = UriUtils.encodeQueryParam(email, StandardCharsets.UTF_8);
        return loadBalancedClient.get()
                .uri(URI.create("http://UTILISATEUR-SERVICE/api/users/search?email=" + encodedEmail))
                .retrieve()
                .bodyToMono(new ParameterizedTypeReference<List<Map<String, Object>>>() {});
    }

    private Mono<KeycloakSessionTarget> prepareKeycloakUser(
            String adminToken, GoogleProfile profile, boolean hasBusinessUser) {
        return findKeycloakUserByEmail(adminToken, profile.email())
                .flatMap(existingKcUser -> handleExistingKeycloakUser(adminToken, profile, existingKcUser, hasBusinessUser))
                .switchIfEmpty(Mono.defer(() -> handleNewKeycloakUser(adminToken, profile, hasBusinessUser)));
    }

    private Mono<KeycloakSessionTarget> handleExistingKeycloakUser(
            String adminToken,
            GoogleProfile profile,
            Map<String, Object> kcUser,
            boolean hasBusinessUser) {
        String keycloakId = stringVal(kcUser.get("id"));
        String username = firstNonBlank(stringVal(kcUser.get("username")), profile.email());

        if (Boolean.FALSE.equals(kcUser.get("enabled"))) {
            return Mono.error(new ForbiddenAuthException("Votre compte est désactivé."));
        }

        return Mono.zip(
                        fetchRealmRoles(adminToken, keycloakId),
                        fetchUserGroups(adminToken, keycloakId))
                .flatMap(tuple -> {
                    List<Map<String, Object>> roles = tuple.getT1();
                    List<Map<String, Object>> groups = tuple.getT2();

                    boolean isAdmin = roles.stream()
                            .anyMatch(r -> "ADMIN".equalsIgnoreCase(stringVal(r.get("name"))));
                    if (isAdmin) {
                        return Mono.error(new ConflictAuthException(
                                "Un compte administrateur existe déjà avec cet e-mail. Connectez-vous avec votre mot de passe."));
                    }

                    boolean isGoogleUser = groups.stream()
                            .anyMatch(g -> GOOGLE_GROUP_NAME.equals(stringVal(g.get("name"))));
                    if (!isGoogleUser) {
                        return Mono.error(new ConflictAuthException(
                                "Un compte existe déjà avec cet e-mail. Connectez-vous avec votre mot de passe."));
                    }

                    String secret = generateSecret();
                    Mono<Void> ensureBusinessUser = hasBusinessUser
                            ? notifyGoogleLogin(profile.email())
                            : createBusinessUser(profile, keycloakId).then();

                    return resetKeycloakPassword(adminToken, keycloakId, secret)
                            .then(ensureBusinessUser)
                            .thenReturn(new KeycloakSessionTarget(keycloakId, username, secret));
                });
    }

    private Mono<KeycloakSessionTarget> handleNewKeycloakUser(
            String adminToken, GoogleProfile profile, boolean hasBusinessUser) {
        String secret = generateSecret();
        return createKeycloakUser(adminToken, profile, secret)
                .flatMap(keycloakId -> {
                    Mono<Void> ensureBusinessUser = hasBusinessUser
                            ? Mono.empty()
                            : createBusinessUser(profile, keycloakId).then();

                    return assignClientRole(adminToken, keycloakId)
                            .then(ensureGoogleGroupId(adminToken))
                            .flatMap(groupId -> addUserToGroup(adminToken, keycloakId, groupId))
                            .then(ensureBusinessUser)
                            .thenReturn(new KeycloakSessionTarget(keycloakId, profile.email(), secret))
                            .onErrorResume(ex -> {
                                log.warn("Rollback Keycloak Google user {} after error: {}", keycloakId, ex.getMessage());
                                return deleteKeycloakUser(adminToken, keycloakId)
                                        .then(Mono.error(ex));
                            });
                });
    }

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
                .bodyToMono(new ParameterizedTypeReference<Map<String, Object>>() {})
                .map(map -> {
                    Object tok = map.get("access_token");
                    if (tok == null) {
                        throw new IllegalStateException("Keycloak admin token missing");
                    }
                    return tok.toString();
                });
    }

    private Mono<Map<String, Object>> findKeycloakUserByEmail(String adminToken, String email) {
        String encodedEmail = UriUtils.encodeQueryParam(email, StandardCharsets.UTF_8);
        URI uri = URI.create(keycloakBaseUrl + "/admin/realms/" + realm + "/users?email=" + encodedEmail + "&exact=true");
        return plainClient.get()
                .uri(uri)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                .retrieve()
                .bodyToMono(new ParameterizedTypeReference<List<Map<String, Object>>>() {})
                .flatMap(users -> {
                    Map<String, Object> match = findExactEmail(users, email);
                    return match != null ? Mono.just(match) : Mono.empty();
                });
    }

    private Mono<List<Map<String, Object>>> fetchRealmRoles(String adminToken, String keycloakId) {
        return plainClient.get()
                .uri(keycloakBaseUrl + "/admin/realms/" + realm + "/users/" + keycloakId + "/role-mappings/realm")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                .retrieve()
                .bodyToMono(new ParameterizedTypeReference<List<Map<String, Object>>>() {});
    }

    private Mono<List<Map<String, Object>>> fetchUserGroups(String adminToken, String keycloakId) {
        return plainClient.get()
                .uri(keycloakBaseUrl + "/admin/realms/" + realm + "/users/" + keycloakId + "/groups")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                .retrieve()
                .bodyToMono(new ParameterizedTypeReference<List<Map<String, Object>>>() {});
    }

    private Mono<String> createKeycloakUser(String adminToken, GoogleProfile profile, String secret) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("username", profile.email());
        payload.put("email", profile.email());
        payload.put("firstName", profile.prenom());
        payload.put("lastName", profile.nom());
        payload.put("enabled", true);
        payload.put("emailVerified", true);
        payload.put("credentials", List.of(Map.of(
                "type", "password",
                "value", secret,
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
                        return Mono.error(new ConflictAuthException(
                                "Un compte existe déjà avec cet e-mail. Connectez-vous avec votre mot de passe."));
                    }
                    return response.bodyToMono(String.class)
                            .defaultIfEmpty("")
                            .flatMap(body -> Mono.error(new IllegalStateException(
                                    "Keycloak user creation failed (" + response.statusCode().value() + "): " + body)));
                });
    }

    private Mono<Void> resetKeycloakPassword(String adminToken, String keycloakId, String secret) {
        Map<String, Object> cred = Map.of(
                "type", "password",
                "value", secret,
                "temporary", false
        );
        return plainClient.put()
                .uri(keycloakBaseUrl + "/admin/realms/" + realm + "/users/" + keycloakId + "/reset-password")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(cred)
                .retrieve()
                .toBodilessEntity()
                .then();
    }

    private Mono<Void> assignClientRole(String adminToken, String keycloakId) {
        return plainClient.get()
                .uri(keycloakBaseUrl + "/admin/realms/" + realm + "/roles/CLIENT")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                .retrieve()
                .bodyToMono(new ParameterizedTypeReference<Map<String, Object>>() {})
                .flatMap(roleRep -> plainClient.post()
                        .uri(keycloakBaseUrl + "/admin/realms/" + realm + "/users/" + keycloakId + "/role-mappings/realm")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .bodyValue(List.of(roleRep))
                        .retrieve()
                        .toBodilessEntity()
                        .then());
    }

    private Mono<String> ensureGoogleGroupId(String adminToken) {
        return findGoogleGroupId(adminToken)
                .switchIfEmpty(Mono.defer(() -> plainClient.post()
                        .uri(keycloakBaseUrl + "/admin/realms/" + realm + "/groups")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .bodyValue(Map.of("name", GOOGLE_GROUP_NAME))
                        .exchangeToMono(response -> {
                            if (response.statusCode().value() == 201) {
                                URI location = response.headers().asHttpHeaders().getLocation();
                                if (location == null) {
                                    return Mono.error(new IllegalStateException("Keycloak did not return group Location header"));
                                }
                                String path = location.getPath();
                                return Mono.just(path.substring(path.lastIndexOf('/') + 1));
                            }
                            if (response.statusCode().value() == 409) {
                                return findGoogleGroupId(adminToken)
                                        .switchIfEmpty(Mono.error(new IllegalStateException("Google group conflict but not found")));
                            }
                            return response.bodyToMono(String.class)
                                    .defaultIfEmpty("")
                                    .flatMap(body -> Mono.error(new IllegalStateException(
                                            "Keycloak group creation failed (" + response.statusCode().value() + "): " + body)));
                        })));
    }

    private Mono<String> findGoogleGroupId(String adminToken) {
        URI uri = URI.create(keycloakBaseUrl + "/admin/realms/" + realm + "/groups?search=" + GOOGLE_GROUP_NAME + "&exact=true");
        return plainClient.get()
                .uri(uri)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                .retrieve()
                .bodyToMono(new ParameterizedTypeReference<List<Map<String, Object>>>() {})
                .flatMap(groups -> groups.stream()
                        .filter(g -> GOOGLE_GROUP_NAME.equals(stringVal(g.get("name"))))
                        .map(g -> stringVal(g.get("id")))
                        .filter(id -> !id.isEmpty())
                        .findFirst()
                        .map(Mono::just)
                        .orElseGet(Mono::empty));
    }

    private Mono<Void> addUserToGroup(String adminToken, String keycloakId, String groupId) {
        return plainClient.put()
                .uri(keycloakBaseUrl + "/admin/realms/" + realm + "/users/" + keycloakId + "/groups/" + groupId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                .retrieve()
                .toBodilessEntity()
                .then();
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

    private Mono<Map<String, Object>> createBusinessUser(GoogleProfile profile, String keycloakId) {
        Map<String, Object> userPayload = new LinkedHashMap<>();
        userPayload.put("nom", profile.nom());
        userPayload.put("prenom", profile.prenom());
        userPayload.put("email", profile.email());
        userPayload.put("telephone", "");
        userPayload.put("adresse", "");
        userPayload.put("role", "CLIENT");
        userPayload.put("keycloakId", keycloakId);

        return loadBalancedClient.post()
                .uri("http://UTILISATEUR-SERVICE/api/users")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(userPayload)
                .retrieve()
                .bodyToMono(new ParameterizedTypeReference<Map<String, Object>>() {});
    }

    private Mono<Void> notifyGoogleLogin(String email) {
        return loadBalancedClient.post()
                .uri("http://UTILISATEUR-SERVICE/api/users/google-login-email")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of("email", email))
                .retrieve()
                .toBodilessEntity()
                .onErrorResume(ex -> Mono.empty())
                .then();
    }

    private Mono<ResponseEntity<Map<String, Object>>> exchangePasswordGrant(String username, String secret) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "password");
        form.add("client_id", frontendClientId);
        form.add("username", username);
        form.add("password", secret);
        form.add("scope", "openid profile email");

        return plainClient.post()
                .uri(keycloakBaseUrl + "/realms/" + realm + "/protocol/openid-connect/token")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(BodyInserters.fromFormData(form))
                .retrieve()
                .bodyToMono(new ParameterizedTypeReference<Map<String, Object>>() {})
                .map(tokenResponse -> {
                    Object accessToken = tokenResponse.get("access_token");
                    if (accessToken == null) {
                        throw new IllegalStateException("Keycloak user access_token missing");
                    }
                    Map<String, Object> body = new LinkedHashMap<>();
                    body.put("access_token", accessToken.toString());
                    if (tokenResponse.get("refresh_token") != null) {
                        body.put("refresh_token", tokenResponse.get("refresh_token").toString());
                    }
                    body.put("expires_in", tokenResponse.getOrDefault("expires_in", 300));
                    return ResponseEntity.ok(body);
                });
    }

    private static Map<String, Object> findExactEmail(List<Map<String, Object>> users, String email) {
        if (users == null) {
            return null;
        }
        for (Map<String, Object> user : users) {
            if (email.equalsIgnoreCase(stringVal(user.get("email")))) {
                return user;
            }
        }
        return null;
    }

    private static String generateSecret() {
        byte[] bytes = new byte[32];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static ResponseEntity<Map<String, Object>> error(HttpStatus status, String message) {
        return ResponseEntity.status(status).body(Map.of("message", message));
    }

    private static String stringVal(Object value) {
        return value == null ? "" : value.toString().trim();
    }

    private static String firstNonBlank(String... values) {
        for (String value : values) {
            if (!isBlank(value)) {
                return value.trim();
            }
        }
        return "";
    }

    private static String sanitizePersonName(String raw, String fallback) {
        if (isBlank(raw)) {
            return fallback;
        }
        String cleaned = raw.replaceAll("[^\\p{L} '\\-]", " ")
                .replaceAll("\\s+", " ")
                .trim();
        return cleaned.isEmpty() ? fallback : cleaned;
    }

    private static boolean isBlank(String s) {
        return s == null || s.trim().isEmpty();
    }

    private static class UnauthorizedAuthException extends RuntimeException {
        UnauthorizedAuthException(String message) {
            super(message);
        }
    }

    private static class ForbiddenAuthException extends RuntimeException {
        ForbiddenAuthException(String message) {
            super(message);
        }
    }

    private static class ConflictAuthException extends RuntimeException {
        ConflictAuthException(String message) {
            super(message);
        }
    }
}
