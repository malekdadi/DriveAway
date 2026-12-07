package com.driveaway.gateway;

import com.driveaway.gateway.controller.FallbackController;
import com.driveaway.gateway.controller.GatewayDashboardController;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cloud.loadbalancer.core.ReactorServiceInstanceLoadBalancer;
import org.springframework.cloud.loadbalancer.support.LoadBalancerClientFactory;
import org.springframework.http.ResponseEntity;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = {
        "eureka.client.enabled=false"
})
class ApiGatewayApplicationTests {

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
        assertNotEquals("RoundRobinLoadBalancer", lb.getClass().getSimpleName());
    }

    @Test
    void gatewayStatusEndpointResponds() {
        Map<String, Object> status = dashboardController.getStatus().block();
        assertNotNull(status);
        assertTrue(status.containsKey("servicesCount"));
        assertTrue(status.containsKey("totalLogs"));
    }
}
