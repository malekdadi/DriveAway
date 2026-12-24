# DriveAway — Full Project Report (`main`) & Step-by-Step Team Guide

> **Audience:** Every teammate (Wissal, Nouha, Malek, Mahmoud, Farah, Achref).  
> **Written simply and step-by-step** so anyone can understand what exists on `main`, download it safely on Windows, run & test their own service **without needing Docker**, and optionally add extra features (*métiers avancés*).

---

## PART 1 — What We Have Built on `main` So Far (From Zero Until Now)

DriveAway is a distributed car rental web platform built according to the ESPRIT AWD microservices architecture. Instead of one big monolithic project, the system is split into **independent microservices** that work together as one unified website (`http://localhost:4200`).

### 1.1 Final Architecture Schema (Sync OpenFeign + Async RabbitMQ + DBs)

![DriveAway Final Architecture](DriveAway_Architecture_Finale.jpg)

```mermaid
flowchart TB
  subgraph Client["User / Admin Browser"]
    ANG["Angular 21 Web App (:4200)\nFront-Office + Notification Bell + /backoffice (7 Admin Tabs)"]
  end

  subgraph Edge["Entry, Identity & Discovery"]
    KC["Keycloak 26.8.2 (:8089)\nOAuth2 / OIDC PKCE + JWT (CLIENT / ADMIN)"]
    GW["Spring Cloud API Gateway (:8080)\nJWT RBAC + Random/Round-Robin LoadBalancer\nCircuitBreaker + Unified Swagger (/swagger-ui.html)"]
    EUR["Netflix Eureka Server (:8761)\nService Discovery (8/8 UP)"]
  end

  subgraph Services["Domain Microservices"]
    USR["utilisateur-service (:8081)\nWissal — Java 17 / Spring Boot"]
    RES["reservation-service (:8082)\nNouha — Java 17 / Spring Boot"]
    FAC["facturation-service (:8083)\nMalek — Java 17 / Spring Boot"]
    AGN["agence-service (:8085)\nMahmoud — Java 17 / Spring Boot"]
    MNT["maintenance-service (:8086)\nFarah — Java 17 / Spring Boot"]
    VEH["vehicule-service (:8087)\nAchref — Java 17 / Spring Boot"]
    NOT["notification-service (:8088)\nCommon — Python 3.12 / Flask"]
  end

  subgraph Broker["Async Event Broker"]
    RMQ["RabbitMQ (:5672 / UI :15672)\nnotification.user | driveaway.notifications\nvehicule.immobilise | location.terminee\ndriveaway.reservation (topic) | paiementQueue | agence.queue"]
  end

  subgraph Databases["Database-per-Service (Polyglot)"]
    H2U[("H2: userdb")]
    MYR[("MySQL: reservation_db")]
    MYF[("MySQL: driveaway")]
    H2A[("H2: agencedb")]
    H2M[("H2: maintenancedb")]
    H2V[("H2: vehiculedb")]
    MGO[("MongoDB:\ndriveaway_notifications")]
  end

  ANG -->|OIDC Login / JWT| KC
  ANG -->|HTTP /api/**| GW
  GW -.->|JWK Certs| KC
  GW -.->|Discover lb://| EUR

  GW --> USR
  GW --> RES
  GW --> FAC
  GW --> AGN
  GW --> MNT
  GW --> VEH
  GW --> NOT

  %% Sync OpenFeign Inter-Service Links (Solid Arrows)
  RES == "OpenFeign: verify client" ==> USR
  RES == "OpenFeign: verify/update car" ==> VEH
  RES == "OpenFeign: verify agency" ==> AGN
  FAC == "OpenFeign: fetch live models" ==> VEH
  AGN == "OpenFeign: available fleet" ==> VEH
  MNT == "OpenFeign: verify car" ==> VEH
  MNT == "OpenFeign: check conflict" ==> RES

  %% Async RabbitMQ Links (Dashed Arrows)
  USR -.->|notification.user| RMQ
  RES -.->|driveaway.reservation / location.terminee| RMQ
  FAC -.->|paiementQueue + notification.user| RMQ
  MNT -.->|vehicule.immobilise + notification.user| RMQ
  AGN -.->|agence.queue| RMQ
  RMQ -.->|vehicule.immobilise + location.terminee| VEH
  RMQ -.->|location.terminee (auto vidange)| MNT
  RMQ -.->|notification.user + driveaway.notifications| NOT

  %% Dedicated Databases
  USR --- H2U
  RES --- MYR
  FAC --- MYF
  AGN --- H2A
  MNT --- H2M
  VEH --- H2V
  NOT --- MGO
```

### 1.1b Cross-Service Dependencies & Frontend Display Matrix (Verified Live)

This table answers: **"If Service A needs data from Service B, does it work in Backend AND display properly in Angular?"**

| Screen / Feature in Angular (`:4200`) | Primary Service | Needs Data From Other Service(s) | Link Type | Frontend Display Status | Quick 30-Second Test |
| :--- | :--- | :--- | :--- | :---: | :--- |
| **`/vehicules`** (Public Catalog) | `vehicule-service` | None (owns catalog + categories + photos) | Direct REST | ✅ **4/4** available cars & images (`uploads/` or `https://`) | Open `/vehicules` as Guest → see 4 available cars with photos |
| **`/agences`** (Network Map + Fleet) | `agence-service` | **`vehicule-service`** (available fleet per agency + GPS tracking) | **Sync OpenFeign** | ✅ **4** available cars + **7** tracked cars (`modeDegrade: false`) | Open `/agences` → click **Flotte disponible** on an agency |
| **`/utilisateurs`** (Profile + KYC + Chatbot) | `utilisateur-service` | **`notification-service`** (via RabbitMQ on user create / block / KYC) | **Async RabbitMQ** | ✅ Account, KYC, Captcha, Chatbot + Bell alerts (`sourceService: utilisateur-service`) | Log in as `client` → save profile → check Notification Bell |
| **`/reservations`** (Book a Car) | `reservation-service` | **`utilisateur-service`** (client ID), **`vehicule-service`** (available IDs), **`facturation-service`** (daily rates), **`agence-service`** (active agencies) | **Angular `forkJoin` + Sync OpenFeign** | ✅ **4/4** available cars (incl. `Mercedes E-Class` **490 DT**) matched with live rates & agencies | Log in as `client` → open `/reservations` → dropdown lists all 4 available cars with prices |
| **`/reservations`** (Confirm / Contract / Return) | `reservation-service` | **`vehicule-service`** (`LOUE`/`DISPONIBLE` + km), **`maintenance-service`** (auto oil check), **`notification-service`** (MongoDB alert) | **Sync OpenFeign + Async RabbitMQ** | ✅ Admin confirms in `/backoffice?tab=reservations` → alert appears in Bell | Admin confirms a non-SUV reservation → check Bell drawer |
| **`/facturation`** (Invoices + PDF + Cash) | `facturation-service` | **`vehicule-service`** (live catalog via OpenFeign), **`notification-service`** (payment alert in MongoDB) | **Sync OpenFeign + Async RabbitMQ** | ✅ **7/7** vehicles priced (incl. `Mercedes-Benz Classe E` **490 DT**), PDF download, cash idempotency, Bell alert | Log in as `client` → create invoice → download PDF → pay cash → check Bell |
| **`/backoffice?tab=maintenance`** | `maintenance-service` | **`vehicule-service`** (exists check + auto status flip), **`reservation-service`** (conflict check), **`notification-service`** (release alert) | **Sync OpenFeign + Async RabbitMQ** | ✅ Immobilising flips car to `EN_MAINTENANCE`; releasing flips it back to `DISPONIBLE` + Bell alert | Admin immobilises vehicle #2 → verify `/backoffice?tab=vehicules` shows `EN_MAINTENANCE` |
| **Header Bell Icon (`app-notifications`)** | `notification-service` | Receives events from **User, Reservation, Facturation, Maintenance** | **Async RabbitMQ → MongoDB** | ✅ Shows unread badge, filters by user email (or all for Admin), marks `LUE` | Log in as `client` or `admin` → click Bell icon top-right |
| **`/backoffice?tab=gateway`** | `api-gateway` | **`eureka-server`** (live service registry & request logs) | **Reactive Gateway** | ✅ Displays `8/8` services UP and live intercepted request log | Log in as `admin` → open `/backoffice` (first tab) |

### 1.2 Timeline: From Zero to the Final `main`

1. **Step 1 — Infrastructure Core (`eureka-server`, `api-gateway`, `vehicule-service`):**
   - Built Eureka Server (`:8761`) so every service registers automatically by name instead of hardcoded URLs.
   - Built reactive Spring Cloud API Gateway (`:8080`) with dynamic routing (`lb://SERVICE-NAME`), Load Balancing (`Random` on vehicles, `Round-Robin` on everything else), CircuitBreaker fallback, live traffic dashboard, and Unified Swagger UI (`/swagger-ui.html`).
2. **Step 2 — Team Microservices Merged & Unified on Java 17:**
   - Integrated everyone's backend modules into `Backend/`: `utilisateur-service` (`:8081`), `reservation-service` (`:8082`), `facturation-service` (`:8083`), `agence-service` (`:8085`), `maintenance-service` (`:8086`), `vehicule-service` (`:8087`).
3. **Step 3 — Shared Advanced Microservice (`notification-service` in Python + MongoDB):**
   - Built in **Python 3.12 / Flask + MongoDB + Pika (RabbitMQ) + Eureka registration** (`:8088`).
   - Listens to `notification.user`, `driveaway.notifications`, and all `driveaway.reservation` exchange events, saves them into MongoDB, and exposes REST APIs (`/api/notifications`) used by the Angular header Notification Bell.
4. **Step 4 — Security Layer with Keycloak (`OAuth2 / OIDC / JWT`):**
   - Configured realm `driveaway` (`admin` / `admin123` with role `ADMIN`, `client` / `client123` with role `CLIENT`).
   - **Important:** Keycloak ONLY handles login & role security (JWT tokens + RBAC). User profile/account/KYC/captcha management still lives cleanly in Wissal's Spring Boot `utilisateur-service`!
5. **Step 5 — Real Inter-Microservice Links (Sync + Async):**
   - **Synchronous (OpenFeign + JWT propagation + Resilience4j fallback):**
     - `reservation-service` checks User, Vehicle, and Agence existence and updates vehicle status/mileage on departure/return.
     - `maintenance-service` checks Vehicle existence and active Reservation conflicts before creating interventions/immobilisations.
     - `facturation-service` fetches live Vehicle models/prices from `vehicule-service` (with local fallback).
     - `agence-service` fetches available vehicles per agency from `vehicule-service`.
   - **Asynchronous (RabbitMQ):**
     - When `maintenance-service` immobilizes or releases a vehicle (`vehicule.immobilise`), `vehicule-service` automatically switches that vehicle between `EN_MAINTENANCE` and `DISPONIBLE`.
     - When `reservation-service` finishes a rental return (`location.terminee` `"vehiculeId:km"`), both `vehicule-service` (updates mileage + `DISPONIBLE`) and `maintenance-service` (`VidangeService` auto-checks oil change threshold) react automatically.
     - Events from `utilisateur-service`, `maintenance-service`, `facturation-service`, and `reservation-service` (`driveaway.reservation` exchange) flow into `notification-service` → **MongoDB** → **Notification Bell** in Angular.
6. **Step 6 — Universal Angular 21 Frontend + Dockerization:**
   - Replaced all scattered test HTMLs with one clean Angular app (`Frontend/DriveAway`) featuring:
     - Public Guest landing page & fleet catalog (`/`).
     - Client tabs (`/utilisateurs`, `/vehicules`, `/reservations`, `/facturation`, `/agences`, `/maintenance`).
     - Notification Bell drawer (`app-notifications`).
     - Protected **Admin Backoffice (`/backoffice`)** with 7 tabs (`Gateway & Eureka Live` + all 6 domain admin panels).
   - Packaged all **14 containers** in `docker-compose.yml` (MySQL, MongoDB, RabbitMQ, Keycloak, Eureka, Gateway, 7 microservices, Angular Nginx).

### 1.3 What Each Person Owns on `main` (Defense Cheat Sheet)

| Teammate | Service & Port | Database | Backend Features Already Built | Angular Frontend Screen |
| :--- | :--- | :--- | :--- | :--- |
| **Wissal Hamraoui** | `utilisateur-service` (`:8081`) | H2 (`userdb`) | User CRUD, Keycloak ID link, Profil/Driver license, **KYC verification**, **Rental Eligibility Score**, **License Expiration Auto-Check + RabbitMQ**, **Captcha**, **Chatbot FAQ** | `/utilisateurs` + `/backoffice?tab=utilisateurs` |
| **Nouha Bel Hadj Maouia** | `reservation-service` (`:8082`) | MySQL (`reservation_db`) | Reservation anti-conflict CRUD, **Contracts + PDFBox + QR Code + OTP E-Signature**, **Surclassement auto**, **Waiting List**, **Options & Stock**, **Price Calendar**, **Fleet Rebalancing Transfers**, **Business Stats**, **9 RabbitMQ domain events** | `/reservations` + `/backoffice?tab=reservations` |
| **Malek Abdnbei Dadi** | `facturation-service` (`:8083`) | MySQL (`driveaway`) | Invoices CRUD, **Dynamic Prices via OpenFeign + Fallback**, **Security Deposits (Cautions)**, **PDFBox Invoices**, **Idempotent Cash Payments**, **Konnect Sandbox Checkout**, **Email Queue**, **Stats**, **RabbitMQ payment alerts** | `/facturation` + `/backoffice?tab=facturation` |
| **Mahmoud Arfaoui** | `agence-service` (`:8085`) | H2 (`agencedb`) | Agencies & Pickup Points CRUD, Opening Hours / One-Way Check, **Haversine Proximity Search**, **Fleet Map Tracking**, **Agency Available Vehicles via OpenFeign**, **RabbitMQ events** | `/agences` + `/backoffice?tab=agences` |
| **Farah Jemmali** | `maintenance-service` (`:8086`) | H2 (`maintenancedb`) | Interventions & Immobilisations CRUD, **Auto-Immobilisation on PLANIFIEE/EN_COURS**, **Auto Vidange Detection from RabbitMQ `location.terminee`**, **TCO per Vehicle**, **KPI Dashboard**, **Nearby Partner Garages**, **OpenFeign Vehicule + Reservation checks** | `/maintenance` + `/backoffice?tab=maintenance` |
| **Achref Reguiai** | `vehicule-service` (`:8087`) + Infra | H2 (`vehiculedb`) | Vehicles & Categories CRUD, Multipart Image Upload, Stats, Custom Fleet Health Indicator, RabbitMQ consumers + **Eureka, Gateway (RBAC + LoadBalancer + CircuitBreaker), Keycloak, Docker Compose** | `/vehicules` + Notification Bell + `/backoffice?tab=gateway` & `vehicules` |
| **Common (Team)** | `notification-service` (`:8088`) | MongoDB (`driveaway_notifications`) | Python Flask REST CRUD, OpenAPI/Swagger, MongoDB persistence + RabbitMQ consumer listening to `notification.user` & `driveaway.notifications` (`driveaway.reservation` exchange) | Header Notification Bell Drawer (`app-notifications`) |

---

## PART 2 — Step-by-Step: How to Download `main` on Your PC

> **IMPORTANT:** Do **NOT** use normal `git pull` on an old local copy! Because we cleaned the Git commit history earlier, follow these **exact 4 commands** once to download the clean `main` without errors.

### Step 1: Open PowerShell in Your Project Folder
Open the `DriveAway` folder in File Explorer → right-click inside empty space → **Open in Terminal** (or `cd path\to\DriveAway` in PowerShell).

### Step 2: Save Any Unpushed Local Experiment (Only If You Were Mid-Edit)
If you didn't write unfinished code right now, skip straight to Step 3. Otherwise copy your folder somewhere safe first!

### Step 3: Reset Cleanly to `origin/main`
Copy and run these exact 3 commands one by one:
```powershell
git fetch origin
git checkout main
git reset --hard origin/main
```
Wait until you see `HEAD is now at ...`. You now have **100% of the final code**!

---

## PART 3 — What Software You Need (NO Docker Required)

Since you do **not** have Docker installed on your laptop, install only these lightweight tools once:

1. **Java JDK 17** *(must be version 17!)*:
   - Check in PowerShell: `java -version`
   - If missing or wrong version, download **Eclipse Temurin JDK 17** or select **JDK 17** inside IntelliJ (`File -> Project Structure -> SDK`).
   - Also check `$env:JAVA_HOME`:
     ```powershell
     $env:JAVA_HOME = "C:\Program Files\Eclipse Adoptium\jdk-17..."  # use your real JDK 17 path
     ```
2. **Node.js (v20 or v22 LTS)**:
   - Needed only to run the Angular Frontend (`npm install` / `npm start`).
   - Check: `node -v` and `npm -v`.
3. **MySQL (Only for Nouha & Malek!)**:
   - **Wissal, Mahmoud, Farah, Achref:** Your services use **H2 in-memory**, so you need **ZERO database installation**!
   - **Nouha (`reservation-service`)** & **Malek (`facturation-service`)**: Start XAMPP MySQL (or local MySQL Server).
     - Default for Nouha: `localhost:3307`, DB `reservation_db`, user `root`, empty password. *(If your MySQL uses port `3306`, see Step 4 below — one env variable fixes it!)*
     - Default for Malek: `127.0.0.1:3306`, DB `driveaway`, user `root`, empty password.

---

## PART 4 — How to Start & Test Your Own Work (NO Docker)

To test locally without Docker, open **3 PowerShell terminals** (or run them in IntelliJ):

### Terminal 1 — Start Eureka Server (`:8761`)
```powershell
cd Backend\eureka-server
.\mvnw.cmd spring-boot:run
```
Wait 15 seconds until you see `Eureka Discovery Server is RUNNING!`, then check **`http://localhost:8761`** in Chrome.

### Terminal 2 — Start API Gateway (`:8080`)
> Without Docker/Keycloak running locally, set `SECURITY_ENABLED=false` so you can test your APIs, Swagger, and Angular screens directly without getting `401 Unauthorized`.

```powershell
cd Backend\api-gateway
$env:SECURITY_ENABLED = "false"
.\mvnw.cmd spring-boot:run
```

### Terminal 3 — Start YOUR Microservice (Pick ONLY Yours Below)

#### A. Wissal (`utilisateur-service` — Port `8081`, DB H2)
```powershell
cd Backend\utilisateur-service
..\api-gateway\mvnw.cmd spring-boot:run
```
- **Check it works:**
  - Open Swagger: **`http://localhost:8081/swagger-ui.html`**
  - Open H2 Console: **`http://localhost:8081/h2-console`** (`JDBC URL: jdbc:h2:mem:userdb`, user `sa`, no password)
  - Test via Gateway: **`http://localhost:8080/api/users`** and **`http://localhost:8080/api/users/captcha/generate`**
- **Run your automated tests:** `..\api-gateway\mvnw.cmd test` → must say **`BUILD SUCCESS`** (`3/3`).

#### B. Nouha (`reservation-service` — Port `8082`, DB MySQL)
1. Start MySQL (XAMPP / MySQL Service).
2. Run in PowerShell *(if your MySQL is on port `3306`, keep the `$env:SPRING_DATASOURCE_URL` line; if `3307`, skip it)*:
```powershell
cd Backend\reservation-service
$env:SPRING_DATASOURCE_URL = "jdbc:mysql://localhost:3306/reservation_db?createDatabaseIfNotExist=true&useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC"
..\api-gateway\mvnw.cmd spring-boot:run
```
- **Check it works:**
  - Open Swagger: **`http://localhost:8082/swagger-ui.html`**
  - Test via Gateway: **`http://localhost:8080/api/reservations`** and **`http://localhost:8080/api/reservations/calendrier-prix`**
- **Run your automated tests (uses H2 automatically, MySQL not even needed!):** `..\api-gateway\mvnw.cmd test` → must say **`Tests run: 79, Failures: 0`**.

#### C. Malek (`facturation-service` — Port `8083`, DB MySQL)
1. Start MySQL on port `3306` (user `root`, empty password — or set `$env:DB_PASSWORD`).
2. Run in PowerShell:
```powershell
cd Backend\facturation-service
$env:SECURITY_ENABLED = "false"
.\mvnw.cmd spring-boot:run
```
- **Check it works:**
  - Open Swagger: **`http://localhost:8083/swagger-ui.html`**
  - Test via Gateway: **`http://localhost:8080/api/factures`** and **`http://localhost:8080/api/factures/vehicules`**
- **Run your automated tests:** `.\mvnw.cmd test` → must say **`Tests run: 5, Failures: 0`**.

#### D. Mahmoud (`agence-service` — Port `8085`, DB H2)
```powershell
cd Backend\agence-service
.\mvnw.cmd spring-boot:run
```
- **Check it works:**
  - Open Swagger: **`http://localhost:8085/swagger-ui.html`**
  - Test via Gateway: **`http://localhost:8080/api/agences`** and **`http://localhost:8080/api/agences/carte/tracking`**
- **Run your automated tests:** `.\mvnw.cmd test` → must say **`Tests run: 7, Failures: 0`**.

#### E. Farah (`maintenance-service` — Port `8086`, DB H2)
```powershell
cd Backend\maintenance-service
.\mvnw.cmd spring-boot:run
```
- **Check it works:**
  - Open Swagger: **`http://localhost:8086/swagger-ui.html`**
  - Test via Gateway: **`http://localhost:8080/api/maintenance/interventions`** and **`http://localhost:8080/api/maintenance/interventions/dashboard`**
- **Run your automated tests:** `.\mvnw.cmd test` → must say **`Tests run: 12, Failures: 0`**.

#### F. Achref (`vehicule-service :8087` + `notification-service :8088`)
- Usually you run everything with **1 command** in Docker (`docker compose up -d --build`). Without Docker: `.\mvnw.cmd spring-boot:run` in `vehicule-service` (`$env:SECURITY_ENABLED="false"` if no Keycloak) and `.\Run-Notification.cmd` in `notification-service`.

---

### Terminal 4 — Start Angular Frontend (`:4200`) to See Your UI Screens
```powershell
cd Frontend\DriveAway
npm install
npm start
```
Then open **`http://localhost:4200`**!
- `Frontend/DriveAway/proxy.conf.json` automatically redirects all `/api/...` calls to your Terminal 2 Gateway (`http://127.0.0.1:8080`).
- **Note on Login without Docker/Keycloak:** Since Keycloak isn't running locally on your PC, you can still:
  1. Test all **public pages** (`/`, `/vehicules`, `/agences`).
  2. Test all **REST endpoints** directly in Unified Swagger (**`http://localhost:8080/swagger-ui.html`**) or Postman because `SECURITY_ENABLED=false` was set in Terminal 2!
  3. Run Angular's built-in checks (`npm run build` and `npm test -- --watch=false` → must say **18/18 passed**).
  4. Whenever you push a new Angular UI improvement to your branch, Achref pulls/merges it into Docker where real Keycloak login (`client`/`client123` and `admin`/`admin123`) works immediately.

---

## PART 5 — What Is Still Optional / What You Can Add (*Métiers Avancés*)

The core project is **100% functional end-to-end**. However, **two teammates** already wrote extra *métiers avancés* in Java that aren't displayed yet in Angular tabs, and two small cross-service polish items are available if you want extra points:

### 1. Nouha (`reservation-service`) — Biggest Quick Win!
**Already working in your Java backend, ready to show in Angular:**
- Price Calendar: `GET /api/reservations/calendrier-prix`
- Options Catalog & Add-ons: `GET /api/reservations/options`, `POST /api/reservations/{id}/options`
- Auto-Upgrade (`Surclassement`): `POST /api/reservations/{id}/surclassement` & `/surclassement/controle`
- Waiting List (`Liste d'attente`): `POST /api/reservations/attente`, `POST /api/reservations/attente/traiter`
- Detailed Stats: `/api/reservations/statistiques/occupation`, `/vehicules-rentables`, `/annulations`

- **Important Business Rule Discovered Live:** In `OptionService.java`, **SUV vehicles** (like `Peugeot 3008` or `Porsche Macan`) require adding the **`ASSURANCE_TOUS_RISQUES`** option (`POST /api/reservations/{id}/options`) before an Admin can confirm the reservation (`409` otherwise). Exposing the Option selector in `reservations-module.html` solves this for SUVs! (For non-SUVs like `Renault Clio` or `Mercedes E-Class`, confirmation works immediately.)
- **Where to add them:**
- Create a branch `git checkout -b polish-nouha`.
- Edit ONLY files inside **`Frontend/DriveAway/src/app/reservations/`** (`reservations-module.html/.ts` for Client options & price calendar, `reservations-admin.html/.ts` for Waiting List + Surclassement + Stats).

### 2. Farah (`maintenance-service`) — Quick KPI/TCO Panel!
**Already working in your Java backend, ready to show in Angular:**
- Vehicle TCO (flags if repair cost > reform threshold): `GET /api/maintenance/interventions/tco/{vehiculeId}`
- KPI Dashboard: `GET /api/maintenance/interventions/dashboard`
- Nearby Partner Garages: `GET /api/maintenance/interventions/garages-proches`

**Where to add them:**
- Create a branch `git checkout -b polish-farah`.
- Edit ONLY files inside **`Frontend/DriveAway/src/app/maintenance/`** (`maintenance-admin.ts` & `.html`) to add a KPI summary bar + "Calculate Vehicle TCO" input box + Nearby Garages list.

### 3. Wissal, Malek, Mahmoud — Already Complete! Optional Polish Ideas:
- **Wissal (`utilisateurs`):** Your KYC verification, Rental Eligibility Score, License Expiry Audit, Captcha, and Chatbot are ALL already wired in Angular (`/utilisateurs` and `/backoffice?tab=utilisateurs`)! Just practice demonstrating all 5 in Swagger + Angular.
- **Malek (`facturation`):** Your Invoices, Cautions, PDF download, Cash Idempotency, Konnect Sandbox, Stats, and Admin Backoffice are ALL wired! Optional nice-to-have: add a `"Facturer"` pre-fill link from a reservation, or include the client's `email` dynamically in `PaiementProducer` when broadcasting to MongoDB (making sure your `BillingIntegrationTest` mock assertion still passes!).
- **Mahmoud (`agences`):** Your Agencies, Pickup Points, Map Tracking, Haversine Proximity, Opening Check, and OpenFeign Available Fleet per Agency are ALL wired in Angular! Optional: add an Agency Create/Edit form directly inside `agences-admin.ts`.

---

## PART 6 — Complete Atelier-by-Atelier Testing Guide (From Scratch + Expected Pass/Fail)

> **Important Note on Keycloak & Wissal's `utilisateur-service`:**  
> Per the professor's rule: **Keycloak is ONLY for security tokens (JWT) and roles (`CLIENT` / `ADMIN`) — NOT for signup or password-reset!**  
> - In `Documentation/keycloak/driveaway-realm.json`: **`"registrationAllowed": false`** and **`"resetPasswordAllowed": false`** are explicitly disabled.  
> - **Wissal's Java code (`Backend/utilisateur-service/`) is 100% untouched** from `origin/user` (`User.java`, `UserController.java`, `UserService.java`, `ProfilService.java` have **0 modified lines** — only `Dockerfile`, `.dockerignore`, and 2 properties lines for Docker/Tailscale regex were added). It holds all business user records, profiles, driver licenses, KYC verification, captcha, and chatbot.  
> - **In Angular & Postman**, DriveAway uses the **Token-Only (`Direct Access Grant`)** flow — **NO redirect to Keycloak's built-in login UI, NO built-in signup, NO password reset!** Clicking **Connexion** on `http://localhost:4200` opens our own DriveAway modal, exchanges credentials behind the scenes for a Keycloak JWT (`CLIENT` or `ADMIN` role), refreshes silently, and never leaves the DriveAway website.

### Test 1 — Atelier Eureka Server (`:8761`)
- **Action:** Open **`http://localhost:8761`** in Chrome (or run `Invoke-RestMethod "http://localhost:8761/eureka/apps"`).
- **✅ Success:** You see **8 applications** with status **`UP`**: `API-GATEWAY`, `VEHICULE-SERVICE`, `UTILISATEUR-SERVICE`, `RESERVATION-SERVICE`, `FACTURATION-SERVICE`, `AGENCE-SERVICE`, `MAINTENANCE-SERVICE`, `NOTIFICATION-SERVICE`.
- **❌ If it flops:** If a service is missing or `DOWN`, wait 30 seconds after startup and check its logs (`docker logs driveaway-<service>`). If running without Docker, verify `EUREKA_SERVER_URL` points to `http://localhost:8761/eureka/`.

### Test 2 — Atelier Observabilité / Actuator
- **Action:** Run in PowerShell:
  ```powershell
  foreach ($p in @("8761","8080","8081","8082","8083","8085","8086","8087","8088")) {
    "$p -> $((Invoke-RestMethod "http://localhost:$p/actuator/health").status)"
  }
  ```
- **✅ Success:** All **9 ports** print **`UP`**.
- **❌ If it flops:** A `503` or connection error means that container/process stopped, or its DB (MySQL/MongoDB) is offline. Run `docker compose up -d` or check `docker logs`.

### Test 3 — Atelier API Gateway, Dynamic Routing, Load Balancing & Unified Swagger
- **Action:**
  1. Open Unified Swagger: **`http://localhost:8080/swagger-ui.html`** (select all 7 services from the top-right dropdown).
  2. Open Gateway Live Dashboard: **`http://localhost:8080/`** (or Angular `/backoffice` as Admin).
  3. Test public vs protected dynamic routes in PowerShell:
     ```powershell
     Invoke-RestMethod "http://localhost:8080/api/vehicules" | Select-Object -First 2
     Invoke-RestMethod "http://localhost:8080/api/agences"   | Select-Object -First 2
     ```
- **✅ Success:** Swagger opens **`200`** with **7/7** service specs (`/v3/api-docs`); Gateway returns JSON lists routed dynamically via `lb://SERVICE-NAME`. (`VEHICULE-SERVICE` uses custom **`RANDOM`** LoadBalancer; all other services use **`ROUND-ROBIN`**; `vehiculeCB` CircuitBreaker protects `/api/vehicules/**`.)
- **❌ If it flops:** `503 Service Unavailable` means Eureka hasn't registered that service yet or Gateway's 10s LoadBalancer cache hasn't refreshed — wait 15 seconds and retry.

### Test 4 — Atelier Keycloak Security (Token-Only JWT + Role Matrix `CLIENT` vs `ADMIN`)
> Remember: **NO built-in Keycloak signup or reset password.** Only fetch JWT tokens and test `401` / `403` / `200`!
- **Step A — Fetch JWT Tokens (PowerShell or Postman `POST`):**
  ```powershell
  $gw = "http://localhost:8080"
  $kc = "http://localhost:8089/realms/driveaway/protocol/openid-connect/token"

  # 1. CLIENT token (password grant)
  $clientJwt = (Invoke-RestMethod -Method POST -Uri $kc -ContentType "application/x-www-form-urlencoded" `
    -Body "grant_type=password&client_id=driveaway-gateway&client_secret=driveaway-gateway-secret&username=client&password=client123").access_token

  # 2. ADMIN token (password grant)
  $adminJwt = (Invoke-RestMethod -Method POST -Uri $kc -ContentType "application/x-www-form-urlencoded" `
    -Body "grant_type=password&client_id=driveaway-gateway&client_secret=driveaway-gateway-secret&username=admin&password=admin123").access_token

  # 3. Service Account token (client_credentials grant — machine-to-machine)
  $svcJwt = (Invoke-RestMethod -Method POST -Uri $kc -ContentType "application/x-www-form-urlencoded" `
    -Body "grant_type=client_credentials&client_id=driveaway-gateway&client_secret=driveaway-gateway-secret").access_token
  ```
- **Step B — Verify RBAC Security Matrix (Expected Results):**

| Call | Token Sent | Expected Status | Meaning |
| :--- | :--- | :---: | :--- |
| `GET /api/vehicules` | None | **`200`** | Public catalog browsing |
| `GET /api/agences` | None | **`200`** | Public agency lookup |
| `GET /api/reservations` | None | **`401`** | Blocked — token required |
| `GET /api/reservations` | `Bearer invalid.token` | **`401`** | Blocked — invalid JWT signature |
| `GET /api/gateway/status` | `CLIENT` | **`403`** | Forbidden — Admin only |
| `GET /api/maintenance/interventions` | `CLIENT` | **`403`** | Forbidden — Admin only |
| `GET /api/factures/stats` | `CLIENT` | **`403`** | Forbidden — Admin only |
| `GET /api/cautions` | `CLIENT` | **`403`** | Forbidden — Admin only (global list) |
| `PUT /api/factures/1` | `CLIENT` | **`403`** | Forbidden — Admin only |
| `PATCH /api/reservations/1/confirmation` | `CLIENT` | **`403`** | Forbidden — Admin only |
| `POST /api/reservations/contrats` | `CLIENT` | **`403`** | Forbidden — Admin only |
| `PATCH /api/reservations/contrats/1/depart` | `CLIENT` | **`403`** | Forbidden — Admin only |
| `GET /api/gateway/status` | `ADMIN` or `svcJwt` | **`200`** | Authorized |
| `GET /api/maintenance/interventions` | `ADMIN` | **`200`** | Authorized |
| `GET /api/factures/stats` | `ADMIN` | **`200`** | Authorized |

- **❌ If it flops:**
  - `Connection refused` on `:8089` → Keycloak container is down (`docker start driveaway-keycloak`).
  - `401` with a valid token → check token expiration (default 5 min) — re-run Step A.
  - `200` where `403` was expected → check `SECURITY_ENABLED=true` on Gateway.

### Test 5 — Atelier OpenFeign (Synchronous Inter-Microservice Calls)
1. **Agence → Véhicule:** `GET http://localhost:4200/api/agences/1/vehicules-disponibles`
   - **✅ Success:** `"modeDegrade": false`, `"vehiculesDisponiblesCount": 4` (real cars from `vehicule-service`).
   - **❌ If it flops (`modeDegrade: true`):** `vehicule-service` is down or unregistered in Eureka.
2. **Facturation → Véhicule:** `GET http://localhost:4200/api/factures/vehicules` (with `Bearer $clientJwt`)
   - **✅ Success:** **7 vehicles**, all **7 priced** (`vehicule-1` Clio `145 DT`, `vehicule-4` Mercedes-Benz Classe E `490 DT`, etc.).
   - **❌ If it flops:** Returns local IDs (`clio`, `3008`...) without `vehicule-` prefix → fallback activated because `vehicule-service` was unreachable.
3. **Reservation → User + Véhicule + Agence:** Creating a reservation checks all 3 services; departing/returning flips vehicle status (`LOUE` → `DISPONIBLE`) and updates mileage!
4. **Maintenance → Véhicule + Reservation:** Creating an immobilisation checks vehicle existence and reservation conflicts.

### Test 6 — Atelier RabbitMQ (Asynchronous Events → DB Updates & MongoDB)
- **Open RabbitMQ UI:** **`http://localhost:15672`** (`guest` / `guest`) → **Queues and Streams**.
- **✅ Success:** Active consumers visible:
  - `vehicule.immobilise` (`1` consumer: `vehicule-service`)
  - `location.terminee` (`2` consumers: `vehicule-service` + `maintenance-service`)
  - `notification.user` (`1` consumer: `notification-service`)
  - `driveaway.notifications` (`1` consumer: `notification-service`, bound to `driveaway.reservation` topic exchange `#`)
- **Live End-to-End Proofs:**
  1. Create a user (`POST /api/users`) → Notification Bell receives `User Created` (`sourceService: utilisateur-service`, recipient = user email).
  2. Immobilise vehicle (`POST /api/maintenance/immobilisations`) → Vehicle flips to **`EN_MAINTENANCE`** in `vehicule-service`! Release (`PATCH .../lever`) → flips back to **`DISPONIBLE`** + MongoDB alert (`sourceService: maintenance-service`).
  3. Confirm reservation (`PATCH /api/reservations/{id}/confirmation`) → MongoDB saves `Réservation #{id} confirmée` (`sourceService: reservation-service`).
  4. Pay invoice cash (`POST /api/factures/{id}/paiements/especes`) → MongoDB saves `Paiement confirmé` (`sourceService: facturation-service`).
  5. Return rental (`PATCH /api/reservations/contrats/{id}/retour`) → `location.terminee` updates vehicle mileage & triggers `VidangeService` auto-check in `maintenance-service`.
- **❌ If it flops:** Open `docker logs driveaway-notification` and confirm `Connected to RabbitMQ rabbitmq:5672` and `storageBackend: "mongodb"`.

### Test 7 — Atelier Docker Compose (14 Containers)
- **Action:** `docker compose up -d --build` then `docker ps --format "table {{.Names}}\t{{.Status}}"`.
- **✅ Success:** **14 containers** running (`12` show **`(healthy)`** + `driveaway-frontend` `:4200` and `driveaway-keycloak` `:8089` Up).
- **❌ If it flops:** Port already in use → stop local Windows RabbitMQ/MySQL/MongoDB/IntelliJ services occupying `3306`, `27017`, `5672`, `8080–8089`, or `8761`.

---

## PART 7 — Golden Rules Before Pushing Any Update

1. **Never commit changes outside your own microservice folder (`Backend/<your-service>/`) and your Angular folder (`Frontend/DriveAway/src/app/<your-module>/`).**
2. **Never hardcode `http://localhost:808X` or IPs** in Angular TypeScript files — always call relative `/api/...` paths.
3. Always run **your backend tests** (`.\mvnw.cmd test` or `..\api-gateway\mvnw.cmd test`) AND **Angular tests** (`cd Frontend\DriveAway; npm run build; npm test -- --watch=false`) before pushing.
4. Push to a new branch (`git push -u origin polish-<yourname>`), NOT directly over `main`, and ask Achref to merge + rebuild Docker.
5. **Defense Prep (Slide 10):** Be ready to open Swagger (`/swagger-ui.html`), your Angular tab, and explain: **(a)** your DB entities, **(b)** your Feign / RabbitMQ links, **(c)** your RBAC roles (`CLIENT` vs `ADMIN`), and **(d)** your Trello/Jira board tasks.
