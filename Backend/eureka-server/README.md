# 📡 DriveAway — Netflix Eureka Discovery Server

**Author**: Achref Reguiai  
**Port**: `8761`  
**Stack**: Java 17 · Spring Boot `3.2.5` · Spring Cloud `2023.0.1` · Spring Boot Actuator  
**Module**: AWD (Applications Web Distribuées) — ESPRIT 2026–2027

---

## 📌 Role in the Architecture

The **Eureka Server** is the central **Service Registry** of the **DriveAway** microservices platform:
- Every microservice (`api-gateway`, `vehicule-service`, `facturation-service`, `reservation-service`, `agence-service`, `utilisateur-service`, `maintenance-service`) registers itself on startup with its logical name (`spring.application.name`), real IP address, port, and `/actuator/health` status.
- Neither the API Gateway nor inter-service OpenFeign clients ever hardcode IP addresses or ports — they query Eureka's registry in real time.
- Eureka does **not** proxy business HTTP traffic; it only tracks live service locations and health.

---

## 🌟 Key Features Implemented

1. **Standalone Registry Mode** (`register-with-eureka: false`, `fetch-registry: false`).
2. **Fast Lab Eviction** (`enable-self-preservation: false`, `eviction-interval-timer-in-ms: 5000`) so stopped instances leave the dashboard quickly during demos.
3. **Smart Network Interface Filtering (`spring.cloud.inetutils`)**:
   - Ignores virtual adapters (`VMnet.*`, `VMware.*`, `vEthernet.*`).
   - Prioritizes Tailscale (`100.`) for cross-PC testing.
4. **Actuator Observability**: Exposes `/actuator/health` and `/actuator/info`.

---

## 🚀 How to Run & Verify

```powershell
cd Backend/eureka-server
.\mvnw.cmd spring-boot:run
```

- **Eureka Dashboard**: `http://localhost:8761` *(or `http://<TAILSCALE_IP>:8761` for teammates)*
- **Registry Endpoint for Clients**: `http://localhost:8761/eureka/` *(or `http://<TAILSCALE_IP>:8761/eureka/`)*
- **Actuator Health**: `http://localhost:8761/actuator/health`
