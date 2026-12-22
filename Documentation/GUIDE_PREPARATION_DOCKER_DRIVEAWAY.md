# DriveAway — Docker Preparation & Final Integration Guide

This guide summarizes all pre-Docker fixes already applied on `main`, what to install and prepare on your Windows PC to run the entire **DriveAway** architecture via **Docker Compose** on a single machine, and the technical justification for every extra dependency compared to a basic course Docker atelier.

---

## 1. Pre-Docker Fixes Already Applied on `main`

Before creating `Dockerfile`s and `docker-compose.yml`, the following blockers were resolved on `main`:

1. **Full restoration of `Backend/vehicule-service`**: Merging `origin/maintenance` had silently deleted 30 files (`VehiculeServiceApplication.java`, REST controllers, entities, DTOs, repositories, mapper, Thymeleaf templates, `data.sql`, etc.). All 30 files were restored cleanly from `origin/api-gateway`.
2. **Java 17 unification across all backend Maven modules**: `Backend/vehicule-service/pom.xml` targeted Java 21 while the other 8 Spring Boot modules targeted Java 17. All 9 `pom.xml` files now use `<java.version>17</java.version>`, allowing a single consistent JDK 17 Docker runtime image.
3. **Removed hardcoded Tailscale IPs & defaults**:
   - `maintenance-service` (`application.properties`): replaced hardcoded `100.103.248.32` with `${INSTANCE_IP:${spring.cloud.client.ip-address}}`, defaulted `EUREKA_SERVER_URL` to `http://localhost:8761/eureka/`, and fixed regex `preferred-networks=100\.`.
   - `reservation-service` (`application.yml`): replaced hardcoded `100.94.170.81` with `${INSTANCE_IP:${spring.cloud.client.ip-address}}`, and defaulted `EUREKA_SERVER_URL` to `http://localhost:8761/eureka/`.
   - `agence-service` (`application.yml`): defaulted `API_GATEWAY_URL` to `http://localhost:8080` and `EUREKA_SERVER_URL` to `http://localhost:8761/eureka/`.
   - `utilisateur-service` (`application.properties`): fixed regex `preferred-networks=100\.` and defaulted `EUREKA_SERVER_URL` to `http://localhost:8761/eureka/`.
   *(Multi-PC Tailscale mode still works anytime by overriding `$env:EUREKA_SERVER_URL="http://<HOST_IP>:8761/eureka/"`.)*
4. **Fixed Angular dev proxy**: `Frontend/DriveAway/proxy.conf.json` now forwards `/api` to `http://127.0.0.1:8080` (API Gateway) instead of `:8090`.
5. **Cleaned empty placeholder folders**: Removed leftover `Backend/config-server/.gitkeep` and `Backend/paiement-service/.gitkeep`.
6. **Verified baseline on `main`**: All **10/10** backend modules pass **121/121** tests (9 Maven modules + `notification-service` pytest).

---

## 2. Host PC Preparation Before Creating Containers

### A. Finish WSL 2 & Docker Desktop Setup (Single-PC Host)
1. Let `wsl --update` finish completely (downloads WSL 2 kernel/runtime).
2. Run the **Docker Desktop for Windows** installer and ensure **"Use WSL 2 instead of Hyper-V"** is checked.
3. Reboot Windows if prompted by the installer, then launch **Docker Desktop** and wait until the engine status shows **Running**.
4. Verify both commands in PowerShell:
   ```powershell
   docker --version
   docker compose version
   ```
5. *(Recommended for 14 containers on 1 PC)* Limit/ensure WSL 2 memory allocation in `C:\Users\<your-user>\.wslconfig` if your laptop has 16 GB+ RAM (e.g., `memory=8GB`, `processors=4`), then restart WSL (`wsl --shutdown`) before starting Docker Desktop.

### B. Free Local Host Ports Before `docker compose up`
When running the full stack in Docker on a single machine, **stop any local non-Docker processes using these ports** to prevent `Bind for 0.0.0.0:xxxx failed: port is already allocated`:
- Close IntelliJ / Spring Boot terminals (`8761`, `8080`, `8081`, `8082`, `8083`, `8085`, `8086`, `8087`)
- Stop local Flask (`8088`) and `Run-Keycloak.cmd` (`8089`)
- Stop the Windows RabbitMQ service (`5672`, `15672`) while Docker runs:
  ```powershell
  Stop-Service RabbitMQ
  ```
- Stop local MySQL / XAMPP (`3306`, `3307`) and local MongoDB (`27017`) if running
- Stop `ng serve` (`4200`)

### C. Commit the Clean Pre-Docker `main` Baseline
Before writing Dockerfiles, commit the verified pre-Docker fixes so you have a clean rollback point:
```powershell
cd "c:\Users\achre\Downloads\projet web distrubué\DriveAway"
git add -A
git commit -m "fix: restore vehicule-service, unify Java 17, clean pre-Docker defaults"
```

### D. Frontend Angular Preparation (Gateway + Keycloak Integration)
1. Install npm packages inside `Frontend/DriveAway`:
   ```powershell
   cd "Frontend\DriveAway"
   npm install
   ```
2. Replace the remaining static/mock arrays in `src/app/drive-page.ts` (`vehicules`, `reservations`, `facturation`, `maintenance`, `utilisateurs`, `notifications`) with live `HttpClient` services calling `/api/...` (following the pattern in `src/app/agences/agence-api.service.ts`).
3. Wire **Keycloak OIDC (PKCE S256)** in Angular using the already-configured public client `driveaway-frontend` in `Documentation/keycloak/driveaway-realm.json` plus an HTTP interceptor attaching `Authorization: Bearer <token>`.
4. Add a `nginx.conf` inside `Frontend/DriveAway` for the production container to reverse-proxy `/api/` and `/uploads/` to `http://api-gateway:8080`.

---

## 3. Target `docker-compose.yml` Architecture (10 App Containers + 4 Infra Containers)

All containers run on a shared bridge network (`driveaway-net`) and resolve one another by **Docker service DNS name** (no `localhost` between containers and no Tailscale IPs):

| Container | Base / Runtime | Host Port | Key Docker Environment Variables |
|---|---|---|---|
| `mysql` | `mysql:8` | `3306` | Init SQL script creating `driveaway` (Malek) + `reservation_db` (Nouha) |
| `mongodb` | `mongo:7` | `27017` | Persistent volume at `/data/db` |
| `rabbitmq` | `rabbitmq:3-management` (or `4-management`) | `5672`, `15672` | `RABBITMQ_DEFAULT_USER=guest`, `RABBITMQ_DEFAULT_PASS=guest` |
| `keycloak` | `quay.io/keycloak/keycloak:26.8.2` | `8089` | `start-dev --http-port=8089 --import-realm` + mount `driveaway-realm.json` |
| `eureka-server` | Multi-stage Maven + Temurin 17 JRE | `8761` | `EUREKA_INSTANCE_HOSTNAME=eureka-server` |
| `api-gateway` | Multi-stage Maven + Temurin 17 JRE | `8080` | `EUREKA_SERVER_URL=http://eureka-server:8761/eureka/`, `KEYCLOAK_JWK_SET_URI=http://keycloak:8089/realms/driveaway/protocol/openid-connect/certs` |
| `utilisateur-service` | Multi-stage Maven + Temurin 17 JRE | `8081` | `EUREKA_SERVER_URL=http://eureka-server:8761/eureka/`, `SPRING_RABBITMQ_HOST=rabbitmq` |
| `reservation-service` | Multi-stage Maven + Temurin 17 JRE | `8082` | `SPRING_DATASOURCE_URL=jdbc:mysql://mysql:3306/reservation_db?...`, `SPRING_RABBITMQ_HOST=rabbitmq`, `EUREKA_SERVER_URL=http://eureka-server:8761/eureka/` |
| `facturation-service` | Multi-stage Maven + Temurin 17 JRE | `8083` | `DB_URL=jdbc:mysql://mysql:3306/driveaway?...`, `KEYCLOAK_JWK_SET_URI=http://keycloak:8089/realms/driveaway/protocol/openid-connect/certs`, `SPRING_RABBITMQ_HOST=rabbitmq`, `EUREKA_SERVER_URL=http://eureka-server:8761/eureka/` |
| `agence-service` | Multi-stage Maven + Temurin 17 JRE | `8085` | `EUREKA_SERVER_URL=http://eureka-server:8761/eureka/`, `API_GATEWAY_URL=http://api-gateway:8080`, `SPRING_RABBITMQ_HOST=rabbitmq` |
| `maintenance-service` | Multi-stage Maven + Temurin 17 JRE | `8086` | `EUREKA_SERVER_URL=http://eureka-server:8761/eureka/`, `SPRING_RABBITMQ_HOST=rabbitmq` |
| `vehicule-service` | Multi-stage Maven + Temurin 17 JRE | `8087` | `EUREKA_SERVER_URL=http://eureka-server:8761/eureka/`, `KEYCLOAK_JWK_SET_URI=http://keycloak:8089/realms/driveaway/protocol/openid-connect/certs`, `RABBITMQ_HOST=rabbitmq`, persistent volume `/app/uploads` |
| `notification-service` | `python:3.12-slim` | `8088` | `EUREKA_SERVER_URL=http://eureka-server:8761/eureka/`, `MONGO_URI=mongodb://mongodb:27017/`, `MONGO_REQUIRED=true`, `RABBITMQ_HOST=rabbitmq` |
| `frontend` | `node:24-alpine` -> `nginx:alpine` | `4200` | Serves Angular production bundle + proxies `/api` & `/uploads` to `http://api-gateway:8080` |

> **Keycloak Tip in Docker (`jwk-set-uri` vs `issuer-uri`)**:
> Browser / Postman clients obtain JWTs from `http://localhost:8089/...` (so the token's `iss` claim is `http://localhost:8089/realms/driveaway`), while `api-gateway`, `vehicule-service`, and `facturation-service` fetch public signing keys internally from `http://keycloak:8089/...`. Because our services configure **`jwk-set-uri`** rather than `issuer-uri`, signature verification succeeds without `iss` hostname mismatch errors.

---

## 4. Defense Explanation: Why Extra Dependencies Are Needed Beyond a Basic Docker Atelier

A typical introductory Docker lab only containerizes `eureka-server`, 1–2 Spring Boot services (with H2), and `api-gateway`. In the full **DriveAway** platform, each extra container/dependency in `docker-compose.yml` is required to satisfy the mini-project specification (`Presentation_MiniProjet_AWD_2026_2027`):

| Extra Dependency / Container | Why It Is Required in DriveAway |
|---|---|
| **Unified `temurin:17-jre-alpine` multi-stage Java builds** | After aligning `vehicule-service` from Java 21 to Java 17, all 9 Spring Boot/Cloud modules share one consistent JDK 17 build/runtime toolchain without host JDK drift. |
| **`mysql:8` (dual databases `driveaway` & `reservation_db`)** | `facturation-service` (local port `3306`) and `reservation-service` (local port `3307`) use `mysql-connector-j`. One `mysql:8` container with an init SQL script isolates both databases (Database-per-Service pattern) and eliminates the local `3306` vs `3307` port discrepancy. |
| **`mongo:7` + `python:3.12-slim` (`notification-service`)** | Satisfies the mandatory **non-Spring Boot + NoSQL** common microservice (Flask + `pymongo` + `pika` + `py-eureka-client`). While local dev allows `mongomock`, Docker runs against a persistent MongoDB container (`MONGO_REQUIRED=true`). |
| **`rabbitmq:management` (built-in Erlang/OTP)** | Powers all **asynchronous AMQP messaging** (`location.terminee`, `notification.user`, `driveaway.notifications`, `paiementQueue`, `vehicule.immobilise`, `agence.queue`) without manually installing Erlang/OTP on Windows. |
| **`keycloak:26.8.2` (`--import-realm`)** | Provides centralized OAuth2/OIDC JWT security (`ADMIN` / `CLIENT` RBAC) with automatic import of `driveaway-realm.json` on startup. |
| **`node:24-alpine` -> `nginx:alpine` (Frontend)** | Compiles the Angular 21 production bundle and reverse-proxies `/api` directly to `api-gateway:8080` inside the Docker network. |
| **Healthchecks (`condition: service_healthy`) + Named Volumes** | Enforces clean startup ordering (Infra -> Eureka -> Microservices -> Gateway -> Frontend) so services don't register `DOWN` during cold boot, and persists uploaded vehicle images (`/app/uploads`) and DB state. |
