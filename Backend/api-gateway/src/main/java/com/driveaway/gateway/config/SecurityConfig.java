package com.driveaway.gateway.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.converter.Converter;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.reactive.CorsConfigurationSource;
import org.springframework.web.cors.reactive.UrlBasedCorsConfigurationSource;
import reactor.core.publisher.Mono;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Edge Security on the central API Gateway backed by Keycloak JWTs (OAuth2 Resource Server).
 * Enforces role separation: ADMIN owns global Backoffice/Dashboard & write operations;
 * CLIENT accesses Front-Office reservation, billing, user profile and notification flows.
 */
@Configuration
@EnableWebFluxSecurity
public class SecurityConfig {

    @Value("${app.security.enabled:true}")
    private boolean securityEnabled;

    @Bean
    public SecurityWebFilterChain securityWebFilterChain(ServerHttpSecurity http) {
        http
                .cors(Customizer.withDefaults())
                .csrf(ServerHttpSecurity.CsrfSpec::disable);

        if (!securityEnabled) {
            return http.authorizeExchange(exchange -> exchange.anyExchange().permitAll()).build();
        }

        return http
                .authorizeExchange(exchange -> exchange
                        // CORS preflight & static/infra/Swagger/health endpoints
                        .pathMatchers(HttpMethod.POST, "/api/stripe/webhook", "/api/users/captcha/verify").permitAll()
                        .pathMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        .pathMatchers(
                                "/",
                                "/index.html",
                                "/favicon.ico",
                                "/eureka/**",
                                "/actuator/**",
                                "/fallback/**",
                                "/swagger-ui.html",
                                "/swagger-ui/**",
                                "/webjars/**",
                                "/v3/api-docs/**",
                                "/*/v3/api-docs",
                                "/*/swagger-ui.html",
                                "/uploads/**",
                                "/api/notifications/hello",
                                "/api/auth/register",
                                "/api/auth/google"
                        ).permitAll()

                        // Public Front-Office catalog browsing & anonymous CAPTCHA challenge
                        .pathMatchers(HttpMethod.GET,
                                "/api/vehicules/**",
                                "/api/categories/**",
                                "/api/agences/**",
                                "/api/users/captcha/generate"
                        ).permitAll()

                        // Global Backoffice & Gateway Admin Dashboard (ADMIN only)
                        .pathMatchers("/backoffice/**", "/backoffice", "/agence-backoffice/**", "/agence-backoffice", "/api/gateway/**").hasRole("ADMIN")

                        // Fleet, Categories, Agencies, Contracts & Maintenance admin write/control operations
                        .pathMatchers(HttpMethod.POST, "/api/vehicules/**", "/api/categories/**", "/api/agences/**", "/api/reservations/contrats",
                                "/api/reservations/contrats/*/etat-des-lieux/**",
                                "/api/reservations/amendes", "/api/reservations/amendes/**",
                                "/api/reservations/objets-trouves").hasRole("ADMIN")
                        .pathMatchers(HttpMethod.PUT, "/api/vehicules/**", "/api/categories/**", "/api/agences/**", "/api/factures/**").hasRole("ADMIN")
                        .pathMatchers(HttpMethod.PATCH,
                                "/api/vehicules/**",
                                "/api/categories/**",
                                "/api/agences/**",
                                "/api/reservations/*/confirmation",
                                "/api/reservations/contrats/*/depart",
                                "/api/reservations/contrats/*/retour",
                                "/api/reservations/contrats/*/caution",
                                "/api/reservations/contrats/*/etat-des-lieux/**",
                                "/api/reservations/contrats/*/resiliation",
                                "/api/reservations/accidents/*/cloture",
                                "/api/reservations/amendes/*/paiement",
                                "/api/reservations/objets-trouves/**"
                        ).hasRole("ADMIN")
                        .pathMatchers(HttpMethod.DELETE, "/api/notifications/tout-effacer").hasAnyRole("CLIENT", "ADMIN")
                        .pathMatchers(HttpMethod.DELETE,
                                "/api/vehicules/**",
                                "/api/categories/**",
                                "/api/agences/**",
                                "/api/factures/**",
                                "/api/reservations/**",
                                "/api/users/**",
                                "/api/profils/**",
                                "/api/notifications/**"
                        ).hasRole("ADMIN")
                        .pathMatchers(HttpMethod.GET, "/api/maintenance/client-requests").hasRole("CLIENT")
                        .pathMatchers(HttpMethod.POST, "/api/maintenance/client-requests").hasRole("CLIENT")
                        .pathMatchers("/api/maintenance/**").hasRole("ADMIN")
                        .pathMatchers(HttpMethod.PUT, "/api/users/*/bloquer", "/api/users/*/activer").hasRole("ADMIN")
                        .pathMatchers(HttpMethod.GET,
                                "/api/factures/stats",
                                "/api/cautions",
                                "/api/reservations/contrats/en-retard",
                                "/api/reservations/contrats/chiffre-affaires",
                                "/api/reservations/accidents",
                                "/api/reservations/amendes",
                                "/api/reservations/amendes/**",
                                "/api/reservations/objets-trouves",
                                "/api/reservations/objets-perdus"
                        ).hasRole("ADMIN")
                        .pathMatchers(HttpMethod.POST, "/api/notifications/**").hasRole("ADMIN")

                        // Front-Office operations allowed to authenticated CLIENT and ADMIN
                        .pathMatchers(
                                "/api/reservations/**",
                                "/api/factures/**",
                                "/api/paiements/**",
                                "/api/cautions/**",
                                "/factures/**",
                                "/paiements/**",
                                "/api/users/**",
                                "/api/profils/**",
                                "/api/utilisateurs/**",
                                "/api/auth/**",
                                "/api/notifications/**"
                        ).hasAnyRole("CLIENT", "ADMIN")

                        .anyExchange().authenticated()
                )
                .oauth2ResourceServer(oauth2 -> oauth2
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(keycloakJwtAuthenticationConverter()))
                )
                .build();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOriginPatterns(List.of("*"));
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("*"));
        config.setAllowCredentials(true);
        config.setMaxAge(3600L);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }

    private Converter<Jwt, Mono<AbstractAuthenticationToken>> keycloakJwtAuthenticationConverter() {
        return jwt -> Mono.just(new JwtAuthenticationToken(jwt, extractAuthorities(jwt)));
    }

    static Collection<GrantedAuthority> extractAuthorities(Jwt jwt) {
        Set<GrantedAuthority> authorities = new HashSet<>();
        addRolesFromMap(jwt.getClaimAsMap("realm_access"), authorities);

        Map<String, Object> resourceAccess = jwt.getClaimAsMap("resource_access");
        if (resourceAccess != null) {
            for (Object clientEntry : resourceAccess.values()) {
                if (clientEntry instanceof Map<?, ?> clientMap) {
                    addRolesFromMap(clientMap, authorities);
                }
            }
        }
        return authorities;
    }

    private static void addRolesFromMap(Map<?, ?> accessMap, Set<GrantedAuthority> target) {
        if (accessMap == null) {
            return;
        }
        Object rolesObj = accessMap.get("roles");
        if (rolesObj instanceof Collection<?> roles) {
            for (Object role : roles) {
                if (role != null) {
                    String normalized = role.toString().trim().toUpperCase();
                    if (!normalized.isEmpty()) {
                        String withPrefix = normalized.startsWith("ROLE_") ? normalized : "ROLE_" + normalized;
                        target.add(new SimpleGrantedAuthority(withPrefix));
                    }
                }
            }
        }
    }
}
