package com.driveaway.agence.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.converter.Converter;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.configurers.HeadersConfigurer;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.SecurityFilterChain;

import java.util.Collection;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Defense-in-depth Keycloak OAuth2 Resource Server configuration for agence-service.
 * Aligns strictly with API Gateway & vehicule-service RBAC rules:
 * - Public GET browsing on /api/agences/** (Front-Office catalog, map, hours, proximity)
 * - ADMIN role required for all write operations (POST/PUT/PATCH/DELETE) and /agence-backoffice/**
 * - Toggleable via SECURITY_ENABLED=false for unauthenticated local development.
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    @Value("${app.security.enabled:true}")
    private boolean securityEnabled;

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                .headers(headers -> headers.frameOptions(HeadersConfigurer.FrameOptionsConfig::sameOrigin));

        if (!securityEnabled) {
            return http.authorizeHttpRequests(auth -> auth.anyRequest().permitAll()).build();
        }

        return http
                .authorizeHttpRequests(auth -> auth
                        .dispatcherTypeMatchers(jakarta.servlet.DispatcherType.ERROR).permitAll()
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        .requestMatchers(
                                "/actuator/**",
                                "/swagger-ui.html",
                                "/swagger-ui/**",
                                "/v3/api-docs/**",
                                "/h2-console/**",
                                "/css/**",
                                "/js/**"
                        ).permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/agences/**").permitAll()
                        .requestMatchers("/agence-backoffice/**", "/agence-backoffice").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/agences/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.PUT, "/api/agences/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.PATCH, "/api/agences/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.DELETE, "/api/agences/**").hasRole("ADMIN")
                        .anyRequest().authenticated()
                )
                .oauth2ResourceServer(oauth2 -> oauth2
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(keycloakJwtAuthenticationConverter()))
                )
                .build();
    }

    private Converter<Jwt, AbstractAuthenticationToken> keycloakJwtAuthenticationConverter() {
        return jwt -> new JwtAuthenticationToken(jwt, extractAuthorities(jwt));
    }

    public static Collection<GrantedAuthority> extractAuthorities(Jwt jwt) {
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
