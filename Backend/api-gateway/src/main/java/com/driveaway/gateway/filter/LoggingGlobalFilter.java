package com.driveaway.gateway.filter;

import com.driveaway.gateway.model.GatewayTrafficLog;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.cloud.gateway.support.ServerWebExchangeUtils;
import org.springframework.core.Ordered;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.net.InetSocketAddress;
import java.net.URI;
import java.util.concurrent.ConcurrentLinkedDeque;

/**
 * Global Request & Response Logger for the DriveAway API Gateway.
 * Gives real-time visibility, traffic auditing, and in-memory dashboard monitoring.
 */
@Component
public class LoggingGlobalFilter implements GlobalFilter, Ordered {

    private static final Logger log = LoggerFactory.getLogger(LoggingGlobalFilter.class);

    // Thread-safe ring buffer for the live monitoring dashboard
    public static final ConcurrentLinkedDeque<GatewayTrafficLog> RECENT_LOGS = new ConcurrentLinkedDeque<>();
    private static final int MAX_LOGS = 60;

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpRequest request = exchange.getRequest();
        long startTime = System.currentTimeMillis();

        InetSocketAddress remoteAddress = request.getRemoteAddress();
        String clientIp = (remoteAddress != null) ? remoteAddress.getAddress().getHostAddress() : "UNKNOWN";
        String method = request.getMethod().name();
        String path = request.getURI().getPath();

        log.info("🌐 [GATEWAY] ---> INCOMING: {} {} | Client IP: {}", method, path, clientIp);

        return chain.filter(exchange).then(Mono.fromRunnable(() -> {
            ServerHttpResponse response = exchange.getResponse();
            long duration = System.currentTimeMillis() - startTime;
            int statusCode = (response.getStatusCode() != null) ? response.getStatusCode().value() : 0;

            // Resolve routed microservice (include host:port so multi-instance LoadBalancing is visible)
            URI targetUri = exchange.getAttribute(ServerWebExchangeUtils.GATEWAY_REQUEST_URL_ATTR);
            String targetService;
            if (targetUri != null && targetUri.getHost() != null) {
                targetService = (targetUri.getPort() > 0)
                        ? targetUri.getHost() + ":" + targetUri.getPort()
                        : targetUri.getHost();
            } else {
                targetService = resolveServiceFromPath(path);
            }

            log.info("🔙 [GATEWAY] <--- COMPLETED: {} {} | Status: {} | Target: {} | Duration: {}ms",
                    method, path, statusCode, targetService, duration);

            // Record to in-memory dashboard traffic monitor (ignore internal dashboard polls)
            if (!path.startsWith("/api/gateway/")) {
                RECENT_LOGS.addFirst(new GatewayTrafficLog(method, path, clientIp, statusCode, duration, targetService));
                while (RECENT_LOGS.size() > MAX_LOGS) {
                    RECENT_LOGS.pollLast();
                }
            }
        }));
    }

    private String resolveServiceFromPath(String path) {
        if (path.startsWith("/api/vehicules") || path.startsWith("/api/categories") || path.startsWith("/backoffice")) {
            return "VEHICULE-SERVICE";
        } else if (path.startsWith("/api/factures") || path.startsWith("/api/paiements") || path.startsWith("/api/cautions") || path.equals("/api/stripe/webhook") || path.startsWith("/factures") || path.startsWith("/paiements")) {
            return "FACTURATION-SERVICE";
        } else if (path.startsWith("/api/reservations")) {
            return "RESERVATION-SERVICE";
        } else if (path.startsWith("/api/agences") || path.startsWith("/agence-backoffice")) {
            return "AGENCE-SERVICE";
        } else if (path.startsWith("/api/utilisateurs") || path.startsWith("/api/users") || path.startsWith("/api/profils") || path.startsWith("/api/auth")) {
            return "UTILISATEUR-SERVICE";
        } else if (path.startsWith("/api/maintenance")) {
            return "MAINTENANCE-SERVICE";
        } else if (path.startsWith("/api/notifications")) {
            return "NOTIFICATION-SERVICE";
        }
        return "API-GATEWAY";
    }

    @Override
    public int getOrder() {
        return -1;
    }
}
