package com.driveaway.gateway;

import com.driveaway.gateway.config.LoggingLoadBalancerDelegate;
import com.driveaway.gateway.controller.FallbackController;
import com.driveaway.gateway.controller.GatewayDashboardController;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.reactive.AutoConfigureWebTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cloud.loadbalancer.core.ReactorServiceInstanceLoadBalancer;
import org.springframework.cloud.loadbalancer.support.LoadBalancerClientFactory;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers;
import org.springframework.test.web.reactive.server.WebTestClient;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = {
        "eureka.client.enabled=false"
})
@AutoConfigureWebTestClient
class ApiGatewayApplicationTests {

    @Autowired
    private WebTestClient webTestClient;

    @Autowired
    private FallbackController fallbackController;

    @Autowired
    private GatewayDashboardController dashboardController;

    @Autowired
    private LoadBalancerClientFactory loadBalancerClientFactory;

    @Test
    void contextLoads() {
        assertNotNull(fallbackController);
        assertNotNull(dashboardController);
    }

    @Test
    void vehiculesFallbackReturnsDegradedResponse() {
        ResponseEntity<Map<String, Object>> response = fallbackController.vehiculesFallback().block();
        assertNotNull(response);
        assertEquals(200, response.getStatusCode().value());
        assertNotNull(response.getBody());
        assertEquals(true, response.getBody().get("degraded"));
        assertEquals("VEHICULE-SERVICE", response.getBody().get("service"));
    }

    @Test
    void vehiculeServiceUsesCustomRandomLoadBalancerBean() {
        ReactorServiceInstanceLoadBalancer lb = loadBalancerClientFactory
                .getInstance("VEHICULE-SERVICE", ReactorServiceInstanceLoadBalancer.class);
        assertNotNull(lb);
        LoggingLoadBalancerDelegate delegate = assertInstanceOf(LoggingLoadBalancerDelegate.class, lb);
        assertEquals("RANDOM", delegate.getStrategy());
    }

    @Test
    void otherServicesUseLoggedRoundRobinLoadBalancer() {
        for (String serviceId : new String[]{"FACTURATION-SERVICE", "RESERVATION-SERVICE", "NOTIFICATION-SERVICE"}) {
            ReactorServiceInstanceLoadBalancer lb = loadBalancerClientFactory
                    .getInstance(serviceId, ReactorServiceInstanceLoadBalancer.class);
            assertNotNull(lb);
            LoggingLoadBalancerDelegate delegate = assertInstanceOf(LoggingLoadBalancerDelegate.class, lb);
            assertEquals("ROUND-ROBIN", delegate.getStrategy());
        }
    }

    @Test
    void globalAdminDashboardAndBackofficeRequireAdminRole() {
        webTestClient.get().uri("/api/gateway/status")
                .exchange()
                .expectStatus().isUnauthorized();

        webTestClient.get().uri("/backoffice")
                .exchange()
                .expectStatus().isUnauthorized();

        webTestClient
                .mutateWith(SecurityMockServerConfigurers.mockJwt()
                        .authorities(new SimpleGrantedAuthority("ROLE_CLIENT")))
                .get().uri("/api/gateway/status")
                .exchange()
                .expectStatus().isForbidden();

        webTestClient
                .mutateWith(SecurityMockServerConfigurers.mockJwt()
                        .authorities(new SimpleGrantedAuthority("ROLE_CLIENT")))
                .get().uri("/backoffice")
                .exchange()
                .expectStatus().isForbidden();

        webTestClient
                .mutateWith(SecurityMockServerConfigurers.mockJwt()
                        .authorities(new SimpleGrantedAuthority("ROLE_CLIENT")))
                .post().uri("/api/vehicules")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{}")
                .exchange()
                .expectStatus().isForbidden();

        webTestClient
                .mutateWith(SecurityMockServerConfigurers.mockJwt()
                        .authorities(new SimpleGrantedAuthority("ROLE_CLIENT")))
                .put().uri("/api/factures/1")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{}")
                .exchange()
                .expectStatus().isForbidden();

        webTestClient
                .mutateWith(SecurityMockServerConfigurers.mockJwt()
                        .authorities(new SimpleGrantedAuthority("ROLE_CLIENT")))
                .patch().uri("/api/reservations/1/confirmation")
                .exchange()
                .expectStatus().isForbidden();

        webTestClient
                .mutateWith(SecurityMockServerConfigurers.mockJwt()
                        .authorities(new SimpleGrantedAuthority("ROLE_CLIENT")))
                .post().uri("/api/reservations/contrats")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{}")
                .exchange()
                .expectStatus().isForbidden();

        webTestClient
                .mutateWith(SecurityMockServerConfigurers.mockJwt()
                        .authorities(new SimpleGrantedAuthority("ROLE_CLIENT")))
                .patch().uri("/api/reservations/contrats/1/depart")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{}")
                .exchange()
                .expectStatus().isForbidden();

        webTestClient
                .mutateWith(SecurityMockServerConfigurers.mockJwt()
                        .authorities(new SimpleGrantedAuthority("ROLE_CLIENT")))
                .get().uri("/api/cautions")
                .exchange()
                .expectStatus().isForbidden();

        webTestClient
                .mutateWith(SecurityMockServerConfigurers.mockJwt()
                        .authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))
                .get().uri("/api/gateway/status")
                .exchange()
                .expectStatus().isOk();

        webTestClient.post().uri("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{}")
                .exchange()
                .expectStatus().isBadRequest();
    }

    @Test
    void gatewayStatusEndpointResponds() {
        Map<String, Object> status = dashboardController.getStatus().block();
        assertNotNull(status);
        assertTrue(status.containsKey("servicesCount"));
        assertTrue(status.containsKey("totalLogs"));
    }
}
