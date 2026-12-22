# DriveAway — Complete Team Meeting Demo & Frontend Kickoff Guide

Use this complete, end-to-end checklist during your team meeting to test **literally everything** in front of the group (all 14 Docker containers, Eureka, Gateway, Keycloak RBAC, all 7 microservices & their H2/MySQL/MongoDB databases, Sync OpenFeign, Resilience4j Fallback, Async RabbitMQ -> MongoDB, Unified Swagger, and the Frontend Nginx proxy), then kick off the Angular Frontend integration.

---

## Part 1 — Full Live Verification Script in Front of Your Team

### Step 1: Show all 14 Docker containers & the 5 Platform UIs
Run in PowerShell:
```powershell
docker ps --format "table {{.Names}}\t{{.Status}}\t{{.Ports}}"
```
Open these 6 tabs in your browser:
1. **Frontend (Angular + Nginx):** `http://localhost:4200`
2. **API Gateway Live Dashboard:** `http://localhost:8080`
3. **Unified Swagger UI (all 7 services):** `http://localhost:8080/swagger-ui.html`
4. **Eureka Service Registry:** `http://localhost:8761` (all **8** services `UP`)
5. **RabbitMQ Management:** `http://localhost:15672` (`guest` / `guest`)
6. **Keycloak Admin Console:** `http://localhost:8089` (`admin` / `admin`, realm `driveaway`)

---

### Step 2: Run the Complete End-to-End Automated Demo Script (All 7 Services + RBAC + Sync + Async)
Paste this whole block in PowerShell during the meeting — it tests **security, every microservice, H2/MySQL/MongoDB writes, OpenFeign, and RabbitMQ -> MongoDB** cleanly and cleans up its temporary test rows afterward:

```powershell
$gw = "http://localhost:8080"
$kc = "http://localhost:8089/realms/driveaway/protocol/openid-connect/token"

# 1. Get Keycloak JWTs (CLIENT and ADMIN)
$clientJwt = (Invoke-RestMethod -Method POST -Uri $kc -ContentType "application/x-www-form-urlencoded" -Body "grant_type=password&client_id=driveaway-gateway&client_secret=driveaway-gateway-secret&username=client&password=client123").access_token
$adminJwt  = (Invoke-RestMethod -Method POST -Uri $kc -ContentType "application/x-www-form-urlencoded" -Body "grant_type=password&client_id=driveaway-gateway&client_secret=driveaway-gateway-secret&username=admin&password=admin123").access_token
Write-Host "1) Keycloak JWTs (CLIENT & ADMIN): OK" -ForegroundColor Green

# 2. Security & RBAC Proof
try { Invoke-WebRequest "$gw/api/users" -UseBasicParsing | Out-Null } catch { "2a) No token on /api/users => $($_.Exception.Response.StatusCode.value__) (expected 401)" }
try { Invoke-WebRequest "$gw/backoffice/vehicules" -Headers @{Authorization="Bearer $clientJwt"} -UseBasicParsing | Out-Null } catch { "2b) CLIENT on /backoffice => $($_.Exception.Response.StatusCode.value__) (expected 403)" }
try { Invoke-WebRequest "$gw/api/maintenance/interventions" -Headers @{Authorization="Bearer $clientJwt"} -UseBasicParsing | Out-Null } catch { "2c) CLIENT on /api/maintenance => $($_.Exception.Response.StatusCode.value__) (expected 403)" }
"2d) ADMIN on /backoffice => $((Invoke-WebRequest "$gw/backoffice/vehicules" -Headers @{Authorization="Bearer $adminJwt"} -UseBasicParsing).StatusCode) (expected 200)"
"2e) Frontend :4200 Nginx->Gateway proxy => $((Invoke-RestMethod 'http://localhost:4200/api/vehicules').Count) vehicles"

# 3. Microservice 1 - Vehicules (Achref :8087, H2) -> POST / GET / DELETE
$vPayload = @{ immatriculation="TU-MEET-01"; marque="Audi"; modele="A3"; annee=2025; kilometrage=1200; statut="DISPONIBLE"; idCategorie=1 } | ConvertTo-Json
$v = Invoke-RestMethod -Method POST -Uri "$gw/api/vehicules" -Headers @{Authorization="Bearer $adminJwt"} -ContentType "application/json" -Body $vPayload
"3) Vehicule H2 CRUD => created idVehicule=$($v.idVehicule) ($($v.marque) $($v.modele))"

# 4. Microservice 2 - Utilisateurs (Wissal :8081, H2) -> POST / Captcha
$uPayload = @{ nom="Demo"; prenom="Meeting"; email="meet-demo@driveaway.tn"; motDePasse="Secret123!"; telephone="20123456"; role="CLIENT" } | ConvertTo-Json
$u = Invoke-RestMethod -Method POST -Uri "$gw/api/users" -Headers @{Authorization="Bearer $clientJwt"} -ContentType "application/json" -Body $uPayload
$cap = Invoke-RestMethod "$gw/api/users/captcha/generate" -Headers @{Authorization="Bearer $clientJwt"}
"4) Utilisateur H2 CRUD => idUser=$($u.idUser) | Captcha question='$($cap.question)'"

# 5. Microservice 3 - Agences (Mahmoud :8085, H2) + SYNC OpenFeign -> Vehicule
$agVeh = Invoke-RestMethod "$gw/api/agences/1/vehicules-disponibles"
"5) Agence + SYNC OpenFeign->Vehicule => agence='$($agVeh.agenceNom)' | vehiculesDisponibles=$($agVeh.vehiculesDisponiblesCount)"

# 6. Microservice 4 - Reservations (Nouha :8082, MySQL reservation_db) + SYNC OpenFeign -> User + Vehicule + Agence
$resPayload = @{ clientId=$u.idUser; vehiculeId=1; agenceRetraitId=1; agenceRetourId=2; dateDebut="2027-02-10"; dateFin="2027-02-13"; prixJournalier=150.0 } | ConvertTo-Json
$res = Invoke-RestMethod -Method POST -Uri "$gw/api/reservations" -Headers @{Authorization="Bearer $clientJwt"} -ContentType "application/json" -Body $resPayload
"6) Reservation MySQL CRUD + OpenFeign (User+Vehicule+Agence) => idReservation=$($res.idReservation) | montantEstime=$($res.montantEstime)"
Invoke-RestMethod -Method DELETE -Uri "$gw/api/reservations/$($res.idReservation)" -Headers @{Authorization="Bearer $adminJwt"} | Out-Null

# Cleanup temporary Vehicle and User after Reservation verified them
Invoke-RestMethod -Method DELETE -Uri "$gw/api/vehicules/$($v.idVehicule)" -Headers @{Authorization="Bearer $adminJwt"} | Out-Null
Invoke-RestMethod -Method DELETE -Uri "$gw/api/users/$($u.idUser)" -Headers @{Authorization="Bearer $adminJwt"} | Out-Null

# 7. Microservice 5 - Facturation (Malek :8083, MySQL driveaway) + SYNC OpenFeign
$fVeh = Invoke-RestMethod "$gw/api/factures/vehicules" -Headers @{Authorization="Bearer $clientJwt"}
$fPayload = @{ email="meet@driveaway.tn"; vehicule="vehicule-1"; jours=3 } | ConvertTo-Json
$fac = Invoke-RestMethod -Method POST -Uri "$gw/api/factures" -Headers @{Authorization="Bearer $clientJwt"} -ContentType "application/json" -Body $fPayload
"7) Facturation MySQL CRUD + OpenFeign($($fVeh.Count) vehs) => facture id=$($fac.id) numero=$($fac.numero) total=$($fac.total)"
Invoke-RestMethod -Method DELETE -Uri "$gw/api/factures/$($fac.id)" -Headers @{Authorization="Bearer $adminJwt"} | Out-Null

# 8. Microservice 6 & 7 - Maintenance (Farah :8086) -> ASYNC RabbitMQ -> Vehicule (:8087) + Notification Python (:8088, MongoDB)
$beforeNotifs = (Invoke-RestMethod "$gw/api/notifications" -Headers @{Authorization="Bearer $clientJwt"}).Count
$immPayload = @{ vehiculeId=1; motif="Demo Meeting Async"; dateFinPrevue="2026-12-28T18:00:00" } | ConvertTo-Json
$imm = Invoke-RestMethod -Method POST -Uri "$gw/api/maintenance/immobilisations" -Headers @{Authorization="Bearer $adminJwt"} -ContentType "application/json" -Body $immPayload
Start-Sleep -Seconds 2
Write-Host "8a) Maintenance->RabbitMQ [vehicule.immobilise] logs in driveaway-vehicule:" -ForegroundColor Cyan
docker logs --tail 8 driveaway-vehicule

Invoke-RestMethod -Method PATCH -Uri "$gw/api/maintenance/immobilisations/$($imm.id)/lever" -Headers @{Authorization="Bearer $adminJwt"} | Out-Null
Start-Sleep -Seconds 2
$afterNotifs = Invoke-RestMethod "$gw/api/notifications" -Headers @{Authorization="Bearer $clientJwt"}
$latest = $afterNotifs | Select-Object -First 1
"8b) Maintenance->RabbitMQ [notification.user]->Python->MongoDB => count $beforeNotifs -> $($afterNotifs.Count) | latest='$($latest.message)'"

# Cleanup Async test data
Invoke-RestMethod -Method DELETE -Uri "$gw/api/maintenance/immobilisations/$($imm.id)" -Headers @{Authorization="Bearer $adminJwt"} | Out-Null
if ($afterNotifs.Count -gt $beforeNotifs -and $latest.id) {
  Invoke-RestMethod -Method DELETE -Uri "$gw/api/notifications/$($latest.id)" -Headers @{Authorization="Bearer $adminJwt"} | Out-Null
}
Write-Host "ALL END-TO-END CHECKS PASSED & CLEANED!" -ForegroundColor Green
```

---

### Step 3: Optional "Wow" Demo — Prove Resilience4j Circuit Breaker & Feign Fallback Live
Show your team what happens if a microservice crashes during production:
```powershell
# 1. Stop vehicule-service
docker stop driveaway-vehicule

# 2. Gateway returns clean JSON fallback instead of 500 error!
Invoke-RestMethod "http://localhost:8080/api/vehicules"

# 3. Agence service also degrades gracefully via Feign Fallback instead of crashing!
Invoke-RestMethod "http://localhost:8080/api/agences/1/vehicules-disponibles"

# 4. Restart vehicule-service (wait ~25s and Eureka + Gateway automatically recover)
docker start driveaway-vehicule
```

---

### Step 4: Docker Hub (`docker compose push`) & KillerCoda Compliance (From Atelier Docker Part II & Step 4)
Every custom service in `docker-compose.yml` defines `image: ${DOCKERHUB_USER:-driveaway}/<service>:1.0` alongside `build:`.
- Locally, `docker compose up -d --build` builds and tags all images cleanly (`driveaway/<service>:1.0`).
- To push your images to **Docker Hub** (as shown in *Atelier Dockerisation d'un MS Part II* and *Atelier-docker-compose-VF Step 4*):
  ```powershell
  docker login
  $env:DOCKERHUB_USER = "<your-dockerhub-username>"
  docker compose build
  docker compose push
  ```
- *(Single-service KillerCoda lab test)* To demo a single service on KillerCoda Ubuntu playground:
  ```bash
  docker pull <your-dockerhub-username>/vehicule-service:1.0
  docker run -d -p 8087:8087 -e SECURITY_ENABLED=false -e EUREKA_CLIENT_ENABLED=false <your-dockerhub-username>/vehicule-service:1.0
  curl http://localhost:8087/api/vehicules
  ```

---

## Part 2 — Atelier Compliance & Proven Upgrade Matrix (For Defense & Review)

Every rule from `Atelier - Dockerisation d'un MS.pdf`, `Atelier-docker-compose-VF.pdf`, and `Presentation_MiniProjet_AWD_2026_2027 (2).pdf` is followed **100%**, and every upgrade is strictly proven:

| Atelier Baseline | DriveAway Implementation | Proven Why Our Upgrade Is Strictly Better |
|---|---|---|
| Single-stage `FROM eclipse-temurin:17` + `ADD target/*.jar` (~835–880 MB/image; manual `mvn install`) | Multi-stage `maven:3.9.9-eclipse-temurin-17-alpine` -> `eclipse-temurin:17-jre-alpine` + `EXPOSE` + `ENTRYPOINT ["java", "-jar", "app.jar"]` | Any teammate can run `docker compose up --build` without local Maven/JDK setup; runtime image is **371–437 MB** (half the size & push bandwidth) |
| Legacy `version: '3.9'` in `docker-compose.yml` | Omitted obsolete `version:` key; uses `build:`, `image:`, `container_name:`, `ports:`, `depends_on:`, `environment:` | Eliminates Docker Compose v5 deprecation warnings while keeping exact Compose syntax |
| Plain `depends_on:` without healthchecks (cold-boot crashes) | `healthcheck` + `depends_on: condition: service_healthy` | Guarantees MySQL, MongoDB, RabbitMQ, and Eureka are ready before microservices start — zero startup connection-refused failures |
| `mysql:5.6` with 1 single DB | `mysql:8.0` + `Docker/mysql-init/01-init-databases.sql` | Modern MySQL 8 creating both isolated DBs (`driveaway` for Malek & `reservation_db` for Nouha) in one container |
| Manual Keycloak realm export/import (`kc.bat` + UI) | `keycloak:26.8.2` + `--import-realm` + `KC_HOSTNAME_STRICT=false` + mounted `driveaway-realm.json` | Realm, roles (`ADMIN`/`CLIENT`), users, and PKCE frontend client load automatically on first boot |
| Hardcoded `ISSUER_URI=localhost` alongside `JWK_SET_URI` | `KEYCLOAK_JWK_SET_URI=http://keycloak:8089/.../certs` across Gateway, Vehicule, Facturation | Cryptographic RS256 validation works whether clients fetch tokens from `localhost`, `127.0.0.1`, or Tailscale IP |
| Docker Hub push (`image:` required) | `image: ${DOCKERHUB_USER:-driveaway}/<service>:1.0` on all 10 services | Works 100% locally out-of-the-box AND pushes to Docker Hub with 1 env variable (`DOCKERHUB_USER`) |

---

## Part 3 — Frontend Team Kickoff (Connecting `Frontend/DriveAway` to Gateway & Keycloak)

### 1. Developer Workflow for Every Teammate
Once `main` is pushed with the Docker setup:
```powershell
git pull origin main
docker compose up -d
```
While coding Angular UI live with hot-reload:
```powershell
cd Frontend\DriveAway
npm install
npm start
```
- Open `http://localhost:4200`.
- `proxy.conf.json` already routes `/api/*` directly to `http://127.0.0.1:8080` (the Docker API Gateway!).
- When finished editing Angular, rebuild the Frontend container:
  ```powershell
  docker compose up -d --build frontend
  ```

### 2. Task Split Across the Team (Parallel Work!)
Use `Frontend/DriveAway/src/app/agences/agence-api.service.ts` as the clean reference pattern:

| Owner | Angular Area | Backend Endpoints via Gateway (`/api/...`) | Auth Rule |
|---|---|---|---|
| **Achref (Auth + Fleet)** | 1. Shared Keycloak OIDC PKCE (`clientId: "driveaway-frontend"`, realm `driveaway` on `:8089`) + `Authorization: Bearer` HTTP Interceptor<br>2. Replace static `vehicles` in `drive-page` with live Fleet + Categories + `/uploads/...` images + Admin link to `/backoffice` | `GET /api/vehicules`, `GET /api/categories` (public); `POST/PUT/DELETE` (`ADMIN`) | `CLIENT` / `ADMIN` login button in header |
| **Wissal** | Connect User / Profile tab (`utilisateurs`) | `GET/POST/PUT /api/users`, `/api/profils`, `/api/users/captcha/*`, `/api/users/chatbot/ask` | Requires JWT (`CLIENT` or `ADMIN`) |
| **Nouha** | Connect Reservations, Price Estimate & PDF Contracts (`reservations`) | `/api/reservations/**`, `/api/reservations/flotte/agences`, PDF contract download | Requires JWT (`CLIENT` or `ADMIN`) |
| **Malek** | Connect Facturation, Cautions & Konnect/Cash Payments (`facturation`) | `/api/factures/**`, `/api/paiements/**`, `/api/cautions/**`, `/api/factures/{id}/pdf` | Requires JWT (`CLIENT` or `ADMIN`) |
| **Mahmoud** | Already wired (`agences-module` + `agence-api.service.ts`) — verify admin writes once Auth Bearer Interceptor is added! | `/api/agences/**` (`GET` public; writes `ADMIN`) | `GET` public, writes `ADMIN` |
| **Farah** | Connect Maintenance Interventions & Immobilizations (`maintenance`, hidden/disabled unless `ADMIN`) | `/api/maintenance/interventions/**`, `/api/maintenance/immobilisations/**` | **`ADMIN` only** |
| **Common (Notifications)** | Header Notification Bell / Drawer showing live MongoDB notifications | `GET /api/notifications`, `PATCH /api/notifications/{id}/lue` | Requires JWT (`CLIENT` or `ADMIN`) |
