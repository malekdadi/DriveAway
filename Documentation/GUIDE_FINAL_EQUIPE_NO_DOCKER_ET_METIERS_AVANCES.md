# DriveAway — Final Team Guide: Remaining Tasks, Local Testing (No Docker) & Métiers Avancés

> **Branch:** `main` (ready for final sync once Achref pushes — run `git reset --hard origin/main`!)  
> **Overall Status:** **Core Product Complete.** All 8 microservices, Eureka, Spring Cloud Gateway, Keycloak OAuth2/JWT, RabbitMQ, MySQL/H2/MongoDB, Angular 21 Universal Front + `/backoffice`, RBAC hardening, README, and 14 Docker containers are verified end-to-end. Only optional **métiers avancés** and your personal final defense checks remain.

---

## 1. Are We 100% Done? What Is Left Right Now

| Item | Owner | Status | Required Action |
| :--- | :--- | :---: | :--- |
| **Achref** (`main` final) | `Done` | Gateway RBAC tightened (`PUT /api/factures/**`, `PATCH /api/reservations/*/confirmation`, `POST /api/reservations/contrats`, `GET /api/cautions` = `ADMIN`), standalone test HTMLs removed, static demo wording cleaned, root `README.md` updated. |
| **Push `main` to GitHub** | **Achref** | ⏳ Next command | Once pushed (`git push origin main`), everyone can pull the final `main`. |
| **Full Browser Click-Through (`:4200`)** | **Achref / Team** | ⏳ Final check | Click Guest -> Client Login -> User/Reservation/Invoice/Notifications -> Admin `/backoffice` (all 7 tabs + image upload) in a browser. |
| **Wire Optional Métiers Avancés & Test** | **Each Teammate** | 🟡 Optional | Expose existing backend métiers avancés in Angular tabs, or polish cross-service RabbitMQ/Feign flows (see Section 5), then test locally. |
| **Project Tracking Board & Defense Prep** | **All** | ⏳ Required (Slide 10) | Ensure Trello / Jira / GitHub Projects is up to date and every member can explain their own DB, Feign calls, RabbitMQ events, Swagger, and Angular tab. |

> **Important Code Caution:** Do **NOT** delete `Backend/vehicule-service/.../BackofficeController.java` — Angular's `VehiculesAdmin` uploads vehicle and category photos via `/api/media-forms/{vehicules|categories}/save` → Gateway `/backoffice/.../save`.

---

## 2. How to Pull `main` & Set Up on Your PC (NO Docker Required)

> Because `main` history was cleaned earlier to remove unwanted bot trailers, **do NOT run a plain `git pull`** if you have an older local `main`. Reset cleanly onto `origin/main` first (once Achref pushes `main`).

### Step 1 — Pull the Final `main` Safely
Open PowerShell in your `DriveAway` folder:
```powershell
git fetch origin
git checkout main
git reset --hard origin/main
```
*(If you want to keep a personal branch later for polishing a module, branch cleanly from `main`: `git checkout -b polish-<your-name>`.)*

### Step 2 — Check Prerequisites (Without Docker)
1. **Java JDK 17** (`java -version` must show `17.x`, and `$env:JAVA_HOME` must point to JDK 17). All Spring Boot services in `Backend/` are unified on Java 17 and include `.\mvnw.cmd`.
2. **Node.js (v20+)** (`node -v`, `npm -v`) for `Frontend/DriveAway`.
3. **Database & Infra (depending on your service):**
   - **H2 In-Memory (Zero install!):** `vehicule-service`, `utilisateur-service`, `agence-service`, `maintenance-service` work out-of-the-box with H2.
   - **MySQL (Local XAMPP / MySQL Server):** Needed **only** by `reservation-service` (default `localhost:3307/reservation_db`, user `root`, empty password) and `facturation-service` (default `127.0.0.1:3306/driveaway`, user `root`, empty password). You can override URL/port/password with environment variables (shown below).
   - **RabbitMQ / MongoDB / Keycloak:**
     - **Option A — Connected Mode (Tailscale to Achref's PC `100.78.116.80`):** No local RabbitMQ/MongoDB/Keycloak needed if Achref keeps his Docker stack running and shares over Tailscale.
     - **Option B — 100% Standalone Mode (Your PC only, completely offline):** Run **Eureka** + **Your Service** + **API Gateway** with security disabled (`$env:SECURITY_ENABLED="false"`) for API & Swagger testing without Keycloak. *(Note: Angular Keycloak PKCE login in the browser still expects Keycloak on `http://127.0.0.1:8089` per `Frontend/DriveAway/proxy.conf.json` — or ask Achref to test full login inside Docker once your changes are pushed.)*

---

## 3. Running & Testing Locally Without Docker

### A. Standalone Setup (Backend + Gateway + Swagger/Postman — Zero Keycloak Needed)
Open **3 PowerShell terminals** inside `DriveAway`:

**Terminal 1 — Eureka Discovery (`:8761`):**
```powershell
cd Backend\eureka-server
.\mvnw.cmd spring-boot:run
```
Wait until `http://localhost:8761` loads.

**Terminal 2 — API Gateway (`:8080`, security disabled for standalone local API dev):**
```powershell
cd Backend\api-gateway
$env:SECURITY_ENABLED = "false"
.\mvnw.cmd spring-boot:run
```
*(To test **with** real Keycloak JWTs via Tailscale instead, omit `SECURITY_ENABLED=false` and set `$env:KEYCLOAK_JWK_SET_URI = "http://100.78.116.80:8089/realms/driveaway/protocol/openid-connect/certs"`.)*

**Terminal 3 — Your Own Microservice:**
Use the command for your specific service from **Section 4** below.

### B. Running Angular Frontend (`:4200`) Without Docker
Open a **4th terminal**:
```powershell
cd Frontend\DriveAway
npm install
npm start
```
Then open **`http://localhost:4200`**:
- `Frontend/DriveAway/proxy.conf.json` automatically forwards:
  - `/api/**`, `/uploads/**`, `/swagger-ui`, `/v3/api-docs`, `/api/media-forms/**` → `http://127.0.0.1:8080` (API Gateway)
  - `/realms/driveaway/`, `/resources/` → `http://127.0.0.1:8089` (Keycloak)
  - `/api-eureka` → `http://127.0.0.1:8761` (Eureka)
- **Important for Angular Login (`:4200`):** Keycloak must be reachable on `localhost:8089` (either via `Documentation\keycloak\Run-Keycloak.cmd` if you have `keycloak-26.8.2`, or by temporarily changing ONLY locally — do not commit — `"target": "http://100.78.116.80:8089"` in `proxy.conf.json` if Achref's Keycloak is online over Tailscale).
- **Important for unit tests without Backend running:**
  ```powershell
  cd Frontend\DriveAway
  npm run build
  npm test -- --watch=false
  ```
  All **5 test files / 18 tests** must pass.

---

## 4. Per-Teammate Local Launch & Test Sheet (No Docker)

| Teammate | Service & Port | Default Local DB | Automated Tests |
| :--- | :--- | :--- | :--- |
| **Wissal** | `utilisateur-service` `:8081` | H2 (`userdb`) | `cd Backend\utilisateur-service; .\mvnw.cmd test` |
| **Nouha** | `reservation-service` `:8082` | MySQL (`localhost:3307/reservation_db`) | `cd Backend\reservation-service; .\mvnw.cmd test` |
| **Malek** | `facturation-service` `:8083` | MySQL (`127.0.0.1:3306/driveaway`) | `cd Backend\facturation-service; .\mvnw.cmd test` |
| **Mahmoud** | `agence-service` `:8085` | H2 (`agencedb`) | `cd Backend\agence-service; .\mvnw.cmd test` |
| **Farah** | `maintenance-service` `:8086` | H2 (`maintenancedb`) | `cd Backend\maintenance-service; .\mvnw.cmd test` |
| **Achref** | `vehicule-service` `:8087` + `notification-service` `:8088` | H2 (`vehiculedb`) / MongoDB (`driveaway_notifications`) | `.\mvnw.cmd test` / `pytest` in `notification-service` |

### Per-Service Start & Smoke Commands

1. **Wissal (`utilisateur-service :8081`)**
   ```powershell
   cd Backend\utilisateur-service
   .\mvnw.cmd spring-boot:run
   ```
   - Test locally: `http://localhost:8081/swagger-ui.html`, `http://localhost:8081/h2-console` (`jdbc:h2:mem:userdb`).
   - Through Gateway: `GET http://localhost:8080/api/users`, `GET http://localhost:8080/api/users/captcha/generate`, `POST http://localhost:8080/api/users/chatbot/ask`.
   - Angular route: `/utilisateurs` and Backoffice tab **Utilisateurs & KYC**.

2. **Nouha (`reservation-service :8082`)**
   - Ensure local MySQL (XAMPP) is running (`3307` default, or pass `$env:SPRING_DATASOURCE_URL` for `3306`):
   ```powershell
   cd Backend\reservation-service
   # Optional if your local MySQL runs on port 3306 instead of 3307:
   $env:SPRING_DATASOURCE_URL = "jdbc:mysql://localhost:3306/reservation_db?createDatabaseIfNotExist=true&useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC"
   .\mvnw.cmd spring-boot:run
   ```
   - Test locally: `http://localhost:8082/swagger-ui.html`.
   - Through Gateway: `GET /api/reservations`, `GET /api/reservations/calendrier-prix`, `GET /api/reservations/statistiques/resume`.
   - *(Note: `POST /api/reservations` calls `vehicule-service`, `utilisateur-service`, and `agence-service` via OpenFeign; run those or expect CircuitBreaker fallback if they are down.)*
   - Angular route: `/reservations` and Backoffice tab **Réservations & contrats**.

3. **Malek (`facturation-service :8083`)**
   - Ensure local MySQL is running on `127.0.0.1:3306`:
   ```powershell
   cd Backend\facturation-service
   $env:SECURITY_ENABLED = "false"   # only if testing without Keycloak
   .\mvnw.cmd spring-boot:run
   ```
   - Test locally: `http://localhost:8083/swagger-ui.html`.
   - Through Gateway: `GET /api/factures`, `GET /api/factures/stats`, `POST /api/factures`, `GET /api/factures/{id}/pdf`, `POST /api/factures/{id}/paiements/especes`.
   - Angular route: `/facturation` and Backoffice tab **Facturation & paiements**.

4. **Mahmoud (`agence-service :8085`)**
   ```powershell
   cd Backend\agence-service
   .\mvnw.cmd spring-boot:run
   ```
   - Test locally: `http://localhost:8085/swagger-ui.html`, `http://localhost:8085/h2-console` (`jdbc:h2:mem:agencedb`).
   - Through Gateway: `GET /api/agences`, `GET /api/agences/carte/tracking`, `GET /api/agences/1/vehicules-disponibles`.
   - Angular route: `/agences` and Backoffice tab **Agences & points**.

5. **Farah (`maintenance-service :8086`)**
   ```powershell
   cd Backend\maintenance-service
   .\mvnw.cmd spring-boot:run
   ```
   - Test locally: `http://localhost:8086/swagger-ui.html`, `http://localhost:8086/h2-console` (`jdbc:h2:mem:maintenancedb`).
   - Through Gateway: `GET /api/maintenance/interventions`, `GET /api/maintenance/interventions/dashboard`, `GET /api/maintenance/immobilisations`.
   - *(Note: `POST /api/maintenance/immobilisations` triggers RabbitMQ `vehicule.immobilise` + `notification.user`; if local RabbitMQ isn't running, point `$env:SPRING_RABBITMQ_HOST` to Tailscale or expect non-blocking Rabbit warn.)*
   - Angular route: `/maintenance` (redirects Admin to Backoffice tab **Maintenance & immobilisations**).

6. **Achref (`vehicule-service :8087` + `notification-service :8088`)**
   - Java backend: `cd Backend\vehicule-service; .\mvnw.cmd spring-boot:run` (`SECURITY_ENABLED=false` only if without Keycloak).
   - Python/Flask Notification service: `cd Backend\notification-service; .\Run-Notification.cmd` (needs local Python 3.10+ & MongoDB on `:27017`, or `docker compose up -d` for all 14 containers).
   - Angular route: `/vehicules`, Notification Bell icon in header, and Backoffice tabs **Gateway & Eureka Live** + **Flotte & catégories**.

---

## 5. How to Add or Expose "Métiers Avancés" (Per Teammate)

Every backend already has strong business logic. Right now, **most missing "métiers avancés" in the UI are actually already implemented in the Spring Boot controllers** and simply need to be exposed cleanly in Angular (or connected cross-service via RabbitMQ/Feign):

### 1. Nouha (`reservation-service` — Highest ROI for Métiers Avancés)
**Already coded in your Java Backend, NOT yet exposed in Angular:**
- **Dynamic Price Calendar:** `GET /api/reservations/calendrier-prix` (`CalendrierPrixController.java`)
- **Automatic Upgrade (Surclassement) & Waiting List (Liste d'Attente):** `SurclassementController.java` (`POST /api/reservations/{id}/surclassement`, `/surclassement/controle`), `ListeAttenteController.java`
- **Options & Stock Management (GPS, Siège Bébé, Conducteur supp.):** `OptionController.java`
- **Detailed Stats Charts/Tables:** `StatistiqueController.java` (`/occupation`, `/vehicules-rentables`, `/duree-moyenne`, `/annulations`, `/chiffre-affaires-mensuel`)
**How to add cleanly:** Add a sub-section or panel inside `Frontend/DriveAway/src/app/reservations/reservations-module.html` (for Clients: Options selector + Price Calendar preview) and `reservations-admin.html` (for Admins: Waiting List actions, Auto-Surclassement trigger, and Occupation/Profitability KPIs).

### 2. Farah (`maintenance-service`)
**Already coded in your Java Backend, NOT yet exposed in Angular:**
- **TCO (Total Cost of Ownership per Vehicle):** `GET /api/maintenance/interventions/tco/{vehiculeId}`
- **Maintenance KPI Dashboard:** `GET /api/maintenance/interventions/dashboard`
- **Nearby Partner Garages:** `GET /api/maintenance/interventions/garages-proches`
**How to add cleanly:** Inside `Frontend/DriveAway/src/app/maintenance/maintenance-admin.ts` & `.html`, add a KPI summary bar calling `/dashboard`, a "Calculate Vehicle TCO" input calling `/tco/{vehiculeId}`, and a Nearby Garages lookup card.
**Cross-service check:** Keep RabbitMQ events (`vehicule.immobilise` consumed by `vehicule-service`, `notification.user` consumed by `notification-service`, and `location.terminee` listened by `LocationConsumer.java`) working as-is.

### 3. Malek (`facturation-service`)
**Already polished & wired in UI (`facturation-module` & `facturation-admin`), plus 2 clean upgrades you can add:**
- **Reservation → Invoice 1-Click Flow:** Add a `"Facturer cette réservation"` link/button from a confirmed Reservation to pre-fill `reservationId`, `montant`, and `vehicule` in Facturation.
- **Targeted RabbitMQ Notifications:** In `PaiementProducer.java`, include the client's real email/username in the `notification.user` JSON payload (`destinataire`) so the Notification Bell filters cleanly per user instead of using a default recipient.
*(Note: `PUT /api/factures/{id}` and `GET /api/cautions` are already locked to `ADMIN` on both Gateway & Facturation `SecurityConfig.java`.)*

### 4. Wissal (`utilisateur-service`)
**Already wired in Backend + Angular (CRUD, Profil, KYC, Permis expiry check, Captcha, Chatbot). High-value polish to add:**
- **Emit Async Notifications (`UserNotificationProducer.java`):** Publish to RabbitMQ queue `notification.user` when an admin **blocks/activates** a user (`/bloquer`, `/activer`) or when **driver's license expiry alerts** trigger (`/controler-expirations`) so the user immediately sees the alert in the Angular Notification Bell drawer (stored in MongoDB).
- **Auto-Onboarding Link:** Ensure the Keycloak authenticated user's email links smoothly to their `utilisateur-service` profile on first visit to `/utilisateurs`.

### 5. Mahmoud (`agence-service`)
**Almost everything is already wired (Agences, Points Retrait, Proximité, Horaires, Carte/Tracking, Fleet via Feign `/{id}/vehicules-disponibles`). Optional polish to add:**
- **Agence Create/Edit Form in `/backoffice` (`agences-admin.ts`):** Verify admins can create/edit agencies directly inside Angular without needing Swagger/Thymeleaf.
- **Closure Event:** Emit a notification on `notification.user` when an agency status toggles to `FERMEE` / `MAINTENANCE` so reservations/users are alerted.

### 6. Achref (`vehicule-service`, `notification-service`, `api-gateway`, `eureka-server`)
**Completed:**
- Gateway RBAC tightened (`PUT /api/factures/**`, `PATCH /api/reservations/*/confirmation`, `POST/DELETE /api/reservations/contrats`, `GET /api/cautions/**` = `ADMIN`).
- Legacy test HTML files (`test-facturation.html`, `test-metiers/`) and static demo wording in `drive-page.html` removed.
- Root `README.md` updated with 1-command `docker compose up -d --build` startup, API/URLs table, and Keycloak credentials (Slide 10 deliverable).
- *(Optional advanced polish if time allows)* Wire `POST /api/notifications` test send or custom alert feed from `/backoffice`.

---

## 6. Rules Before Pushing Any Polish Branch

1. **Test your unit tests** (`.\mvnw.cmd test`) AND **build Angular without errors** (`cd Frontend\DriveAway; npm run build; npm test -- --watch=false`).
2. **Never hardcode IPs or ports** (`http://localhost:808*` or `100.78.*`) inside `Frontend/DriveAway/src/` — always use relative `/api/...` paths so both `ng serve` (`proxy.conf.json`) and Docker (`nginx.conf`) work seamlessly.
3. **Stay strictly inside your own service folder and Angular module** (`Frontend/DriveAway/src/app/<your-module>/`) so merging back into `main` stays conflict-free.
