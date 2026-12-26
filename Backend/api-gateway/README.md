# 🚪 DriveAway — Central API Gateway & Observability Hub

**Author**: Achref Reguiai  
**Port**: `8080`  
**Stack**: Java 17 · Spring Boot `3.2.5` · Spring Cloud `2023.0.1` · Spring WebFlux (Netty) · Spring Cloud LoadBalancer · Resilience4j · SpringDoc OpenAPI `2.5.0`

---

## 📌 Role in the Architecture

The **API Gateway** is the **Single Point of Entry** (non-blocking reactive Reverse Proxy) for external clients (Angular frontend, Backoffice browser requests, Postman, mobile clients). Clients call **only port `8080`** and never talk directly to internal microservice ports.

---

## 🌟 Key Features Implemented

1. **100% Dynamic Eureka Routing (`@EnableDiscoveryClient` + `lb://`)**:
   - Resolves targets dynamically from Eureka using `lb://SERVICE-NAME` with zero hardcoded microservice IPs.
   - Enables `discovery.locator.enabled: true` (`lower-case-service-id: true`) so any registered service is also reachable at `/{service-name}/**`.
   - Overridable registry URL via `${EUREKA_SERVER_URL:http://localhost:8761/eureka/}` (works locally, over Tailscale, and in Docker).
2. **Per-Service Load Balancing (`RandomLoadBalancer` + `RoundRobinLoadBalancer`)**:
   - Uses a custom logged **`RandomLoadBalancer`** specifically for `VEHICULE-SERVICE` (`VehiculeLoadBalancerConfig` + `LoadBalancerConfig`, `cache.ttl: 10s`).
   - All other microservices use the default **`RoundRobinLoadBalancer`**.
3. **Resilience4j Circuit Breaker & Fallback (`FallbackController`)**:
   - Protects `/api/vehicules/**` and `/api/categories/**` with `CircuitBreaker` (`vehiculeCB`, 5s TimeLimiter) returning a clean JSON degraded response at `/fallback/vehicules` when downstream instances are down.
4. **Redirect & CORS Safety (`RewriteLocationResponseHeader` + `DedupeResponseHeader`)**:
   - Rewrites Backoffice `302` redirects cleanly to the Gateway host/port and deduplicates CORS headers from downstream controllers.
5. **Real-Time Traffic Control Center & `LoggingGlobalFilter`**:
   - Non-blocking reactive `GlobalFilter` recording method, path, client IP, resolved target `host:port`, HTTP status, and latency into an in-memory ring buffer displayed live at **`http://localhost:8080/`**.
6. **Unified Swagger UI Portal & Actuator**:
   - Aggregates OpenAPI specs at **`http://localhost:8080/swagger-ui.html`**.
   - Exposes `/actuator/health`, `/actuator/info`, `/actuator/metrics`, and `/actuator/gateway/routes`.

---

## 🗺️ Route Mapping Table

| Route ID | Incoming Gateway Path | Destination (Eureka) | Extra Filters |
| :--- | :--- | :--- | :--- |
| `vehicule-service-routes` | `/api/vehicules/**`, `/api/categories/**` | `lb://VEHICULE-SERVICE` | `CircuitBreaker` (`vehiculeCB`) + `RandomLoadBalancer` |
| `vehicule-service-ui-routes` | `/uploads/**`, `/backoffice/**`, `/backoffice` | `lb://VEHICULE-SERVICE` | `RewriteLocationResponseHeader` |
| `reservation-service-routes` | `/api/reservations/**` | `lb://RESERVATION-SERVICE` | Global `DedupeResponseHeader` |
| `agence-service-routes` | `/api/agences/**` | `lb://AGENCE-SERVICE` | Global `DedupeResponseHeader` |
| `facturation-service-routes` | `/api/factures/**`, `/api/paiements/**`, `/api/cautions/**`, `/api/stripe/webhook`, `/factures/**`, `/paiements/**` | `lb://FACTURATION-SERVICE` | Global `DedupeResponseHeader` |
| `utilisateur-service-routes` | `/api/utilisateurs/**`, `/api/users/**`, `/api/profils/**`, `/api/auth/**` | `lb://UTILISATEUR-SERVICE` | Global `DedupeResponseHeader` |
| `user-service-routes` | `/api/users/**`, `/api/profils/**`, `/api/utilisateurs/**`, `/api/auth/**` | `lb://USER-SERVICE` | Global `DedupeResponseHeader` |
| `maintenance-service-routes` | `/api/maintenance/**` | `lb://MAINTENANCE-SERVICE` | Global `DedupeResponseHeader` |

---

## 🚀 How to Run & Monitor

```powershell
cd Backend/api-gateway
.\mvnw.cmd spring-boot:run
```

For remote Eureka / Docker:
```powershell
$env:EUREKA_SERVER_URL = "http://<EUREKA_HOST>:8761/eureka/"
.\mvnw.cmd spring-boot:run
```

### Key URLs
- **Gateway Live Dashboard**: `http://localhost:8080/`
- **Unified Swagger Portal**: `http://localhost:8080/swagger-ui.html`
- **Active Gateway Routes**: `http://localhost:8080/actuator/gateway/routes`
- **Gateway Health & Info**: `http://localhost:8080/actuator/health` · `http://localhost:8080/actuator/info`
