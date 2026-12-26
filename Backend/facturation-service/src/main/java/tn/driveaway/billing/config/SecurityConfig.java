package tn.driveaway.billing.config;

import java.util.Collection;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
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
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Defense-in-depth Keycloak OAuth2 Resource Server protection for facturation-service.
 * Matches API Gateway RBAC rules (ADMIN for stats, invoice updates/deletes, global cautions list;
 * CLIENT/ADMIN for invoices/payments); set SECURITY_ENABLED=false for unauthenticated local API dev.
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    @Value("${app.security.enabled:true}")
    private boolean securityEnabled;

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http.csrf(AbstractHttpConfigurer::disable);

        if (!securityEnabled) {
            return http.authorizeHttpRequests(auth -> auth.anyRequest().permitAll()).build();
        }

        return http
            .authorizeHttpRequests(auth -> auth
                .dispatcherTypeMatchers(jakarta.servlet.DispatcherType.ERROR).permitAll()
                .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/stripe/webhook").permitAll()
                .requestMatchers(
                    "/actuator/**",
                    "/swagger-ui.html",
                    "/swagger-ui/**",
                    "/v3/api-docs/**",
                    "/api/paiements/disponibilite",
                    "/api/factures/vehicules/**"
                ).permitAll()
                .requestMatchers(HttpMethod.GET, "/api/factures/stats", "/api/cautions").hasRole("ADMIN")
                .requestMatchers(HttpMethod.PUT, "/api/factures/**").hasRole("ADMIN")
                .requestMatchers(HttpMethod.DELETE, "/api/factures/**").hasRole("ADMIN")
                .requestMatchers("/api/**").hasAnyRole("CLIENT", "ADMIN")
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
        if (accessMap == null) return;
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
