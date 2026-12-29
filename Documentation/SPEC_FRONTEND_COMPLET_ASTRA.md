# DriveAway — Complete Frontend & Universal Backoffice Specification (For Malek & Astra)

> **Purpose of this document:** Give Malek's **Astra (ChatGPT)** 100% of the verified backend API contracts, exact JSON payloads, Keycloak RBAC rules, visual/UX design system, and verification commands so Astra can build the **entire upgraded Angular 21 Front-Office + Universal Admin Backoffice** in one clean pass, verify it locally without Docker, and push cleanly for Achref to test in Docker and merge into `main`.

---

## 1. Critical Git & Environment Rules (Malek Has NO Docker)

1. **Pull latest `main` cleanly first (**DO NOT** merge old local commits):**
   ```powershell
   git fetch origin
   git checkout main
   git reset --hard origin/main
   ```
2. **Work on a dedicated branch `front-complete` (so `main` stays safe until Achref tests in Docker):**
   ```powershell
   git checkout -b front-complete
   ```
3. **Scope strictly limited to `Frontend/DriveAway/`:**
   - **DO NOT** edit, delete, or move anything inside `Backend/`, `Docker/`, `Documentation/`, `docker-compose.yml`, or `Frontend/DriveAway/Dockerfile` / `Frontend/DriveAway/nginx.conf`.
   - You MAY update `Frontend/DriveAway/proxy.conf.json` to also proxy `/uploads` (alongside `/api`) to `http://127.0.0.1:8080`.
4. **Local verification commands (no Docker required on Malek's PC):**
   ```powershell
   cd Frontend\DriveAway
   npm install
   npx tsc --noEmit
   npm run build
   npm test
   ```
   - `npm run build` MUST pass with zero errors (because `Frontend/DriveAway/Dockerfile` runs `npm ci && npm run build` and copies `dist/DriveAway/browser`).
   - All existing Vitest specs (`app.spec.ts`, `agences-module.spec.ts`) MUST still pass (plus any new specs you add).
   - Never hardcode `localhost:808x` API URLs inside Angular services — ALWAYS call relative `/api/...` and `/uploads/...` URLs (Docker Nginx forwards `/api/` and `/uploads/` to `http://api-gateway:8080`, and `proxy.conf.json` forwards them to `http://127.0.0.1:8080` in dev).
5. **When finished & self-reviewed, push ONLY `front-complete`:**
   ```powershell
   git add Frontend/DriveAway
   git commit -m "feat(frontend): complete Keycloak auth, upgraded Front-Office and Universal Admin Backoffice"
   git push -u origin front-complete
   ```
   *(Then tell Achref to pull `front-complete` and run `docker compose up -d --build frontend` to test everything live!)*

---

## 2. Final UI Architecture & Visual Design Direction

Replace the need for any scattered legacy HTML test pages (`test-facturation.html`, `vehicule-service/templates/*.html`, `agence-service/templates/*.html`, `api-gateway/index.html`, `maintenance-service/test-metiers/index.html`) by delivering **one cohesive, production-grade Angular 21 application**:

1. **Public Guest Experience vs. Authenticated User Logic (Standard Website Flow):**
   - **Homepage (`/`):** Works as a welcoming public landing page for guests — presents DriveAway clearly (editorial Porsche Macan hero, services overview, public fleet showcase, public agencies preview, rental guide steps, fleet stats, FAQ) and lets guests **browse & inspect** public catalog views (`/vehicules`, `/agences`).
   - **Protected Actions Require Sign-In (Keycloak):** Guests can **see** the navigation links, vehicles, agencies, and action buttons (e.g., *"Réserver"*, *"Mes factures"*, *"Espace client"*), **but cannot use transactional/personal features unless they sign in** (`CLIENT` or `ADMIN` via Keycloak).
   - If a guest navigates to `/reservations`, `/facturation`, or `/utilisateurs` (or clicks a protected booking/billing/profile action), display a clean, inviting **"Connexion requise"** gate/card with a 1-click **"Se connecter avec Keycloak"** button (`authService.login()`), instead of showing broken empty forms or raw `401` errors!
   - **Admin Backoffice (`/backoffice`):** Strictly reserved for **`ADMIN`** via `adminGuard` (hidden from guests and `CLIENT` users).

2. **Public & Client Front-Office (`http://localhost:4200`)**
   - Preserve and elevate the existing DriveAway visual language already in `Frontend/DriveAway/src/styles.css` (and preserve `.night-mode` support!):
     - **Palette:** Navy Ink `--ink: #071e3a`, Brand Red `--brand-red: #e60026`, Action Red `--action-red: #ce0023`, Dark Red `--red-dark: #a9001d`, Paper `--paper: #f5f8fc`, Border `--line: #d9e3ee`.
     - **Fonts & Icons:** `Manrope` + `Material Symbols Outlined` (+ optional `JetBrains Mono` in Backoffice for IDs, plates, invoice numbers, and Gateway logs).
   - Upgrade **all 6 Front-Office routes** (`/vehicules`, `/agences`, `/reservations`, `/facturation`, `/utilisateurs`, `/maintenance`) with smooth loading skeletons, inline/toast alerts, modals/drawers, and clean responsive cards.

3. **Dedicated Notification Service Interface (Side Bell Icon + Slide-Over Drawer):**
   - When the user is signed in (`CLIENT` or `ADMIN`), display a dedicated **Notification Bell Icon** on the **side of the header bar** (next to the user profile/auth button) with a live unread badge count (`statut !== 'LUE'`).
   - Clicking the icon opens a dedicated **side slide-over Notification Interface / Drawer** connected to the Python/Flask + MongoDB `notification-service`:
     - Status filter pills (`Toutes`, `Non lues`, `Lues`) and source badges (`reservation-service`, `facturation-service`, `maintenance-service`, `utilisateur-service`).
     - Rich cards showing title, message, type color pill (`INFO`, `PAIEMENT`, `ALERTE_MAINTENANCE`), date/time, and read state.
     - Actions: **"Marquer comme lue"** (`PATCH /api/notifications/{id}/lue`), **"Rafraîchir"** (`GET /api/notifications`), and for `ADMIN` **"Supprimer"** (`DELETE /api/notifications/{id}`).

4. **Universal Admin Backoffice (`/backoffice` — Keycloak Role `ADMIN` Only)**
   - Protected by `adminGuard`; the nav/header button to `/backoffice` MUST only appear when logged in as `ADMIN`.
   - Clean sidebar + KPI header workspace combining the clarity of `vehicule-service` Backoffice, `test-facturation.html` summary cards, and the live dark/navy telemetry look of `api-gateway/index.html`.
   - Includes **7 Admin Tabs** + a quick external button to **Unified Swagger (`http://localhost:8080/swagger-ui.html`)** & **Eureka (`http://localhost:8761`)**.

---

## 3. Shared Keycloak Auth & Header Requirements (`src/app/auth/` & `app.html`)

### Keycloak Settings (Already Configured in `Documentation/keycloak/driveaway-realm.json`)
- **Keycloak URL:** `http://localhost:8089` (configurable cleanly in one constant/environment file)
- **Realm:** `driveaway`
- **Public Angular Client ID:** `driveaway-frontend` (Authorization Code + PKCE `S256`, `redirectUris: ["http://localhost:4200/*", "http://localhost:8080/*"]`)
- **Seeded Test Users:**
  - `admin` / `admin123` (Realm role: `ADMIN`)
  - `client` / `client123` (Realm role: `CLIENT`)

### What to Implement
1. **`AuthService` (`keycloak-js`):**
   - `init()` cleanly with graceful handling if Keycloak is unreachable when Malek runs UI-only without Docker (do NOT freeze/blank the whole Angular app if `:8089` is offline — allow public catalog browsing and display a subtle status message when clicking Login if Keycloak is unreachable!).
   - Signals: `isLoggedIn`, `username`, `fullName`, `roles`, `isAdmin` (`ADMIN`), `isClient` (`CLIENT`).
   - Methods: `login()`, `logout()`, `getValidToken()`.
2. **Functional HTTP Interceptor (`authInterceptor` in `src/app/app.config.ts`):**
   - Use `provideHttpClient(withInterceptors([authInterceptor]))`.
   - For requests starting with `/api/`, attach `Authorization: Bearer <token>` if logged in.
3. **`adminGuard` (`src/app/auth/admin.guard.ts`):**
   - Applied to `/backoffice` route in `app.routes.ts`. Redirects unauthenticated or non-`ADMIN` users safely to `/` with a clear notice.
4. **Header Additions (`app.html` + `app.ts`):**
   - Keep Logo, 6 module links, and existing Day/Night toggle.
   - Add **Auth Controls on the right**: `"Se connecter"` button when logged out; user pill (`username` + `CLIENT`/`ADMIN` badge + **"Backoffice"** link ONLY if `ADMIN` + **"Déconnexion"** button) when logged in.
   - Add **Dedicated Notification Side Icon + Slide-Over Drawer** next to the user auth controls (visible ONLY when logged in — consumes MongoDB `/api/notifications`, shows unread badge `statut !== 'LUE'`, opens a clean side panel on click with status filters and `PATCH /api/notifications/{id}/lue`).

---

## 4. Exact Verified API Gateway Security Matrix (`SecurityConfig.java`)

Every call goes through `API Gateway` (`:8080` -> relative `/api/...`):

- **Public (`permitAll` — no JWT needed):**
  - `GET /api/vehicules/**`, `GET /api/categories/**`, `GET /api/agences/**`, `GET /uploads/**`, `GET /api/notifications/hello`
- **`ADMIN` Role Only (returns `403` for `CLIENT`):**
  - `GET /api/gateway/status`, `GET /api/gateway/logs`
  - `/api/maintenance/**` (ALL methods: GET/POST/PUT/PATCH/DELETE)
  - `POST`, `PUT`, `PATCH`, `DELETE` on `/api/vehicules/**`, `/api/categories/**`, `/api/agences/**`
  - `DELETE` on `/api/factures/**`, `/api/reservations/**`, `/api/users/**`, `/api/profils/**`, `/api/notifications/**`
  - `PUT /api/users/*/bloquer`, `PUT /api/users/*/activer`
  - `GET /api/factures/stats`
  - `GET /api/reservations/contrats/en-retard`, `GET /api/reservations/contrats/chiffre-affaires`
  - `POST /api/notifications/**`
- **Stripe** — `POST /api/stripe/webhook` requires a valid Stripe signature.
- **`CLIENT` or `ADMIN` Role (`401` if unauthenticated):**
  - All other endpoints under `/api/reservations/**`, `/api/factures/**`, `/api/paiements/**`, `/api/cautions/**`, `/api/users/**`, `/api/profils/**`, `/api/notifications/**`.

---

## 5. Exact Backend API Contracts & Field Names (All 7 Services)

### A. Gateway Live (`ADMIN` — Backoffice Tab 1)
- `GET /api/gateway/status` -> `{ servicesCount: number, services: string[], totalLogs: number, timestamp: number }`
- `GET /api/gateway/logs` -> `Array<{ timestamp, method, path, clientIp, targetService, status, durationMs }>`

### B. Vehicule & Categorie Service (`src/app/vehicules/`)
- **`VehiculeResponse`:** `{ idVehicule: number, immatriculation: string, marque: string, modele: string, annee: number, kilometrage: number, statut: string, images: string[], categorie: CategorieResponse }`
- **`VehiculeRequest`:** `{ immatriculation, marque, modele, annee, kilometrage, statut, idCategorie }` (statuts e.g. `DISPONIBLE`, `LOUE`, `EN_MAINTENANCE`, `HORS_SERVICE`)
- **`CategorieResponse`:** `{ idCategorie: number, nom: string, description: string, statut: boolean, imageUrl: string, nombreVehicules: number }`
- **`CategorieRequest`:** `{ nom, description, statut }`
- **Endpoints:**
  - `GET /api/vehicules` | `GET /api/vehicules/disponibles` | `GET /api/vehicules/statut/{statut}` | `GET /api/vehicules/categorie/{idCategorie}` | `GET /api/vehicules/search?marque=`
  - `POST /api/vehicules` | `PUT /api/vehicules/{id}` | `DELETE /api/vehicules/{id}` | `PATCH /api/vehicules/{id}/statut` (`ADMIN`)
  - `GET /api/categories` | `POST /api/categories` | `PUT /api/categories/{id}` | `DELETE /api/categories/{id}` (`ADMIN`)
- **Front-Office:** Replace hardcoded `vehicles` in `drive-page.ts` with live `GET /api/vehicules` & `GET /api/categories` (with graceful visual fallback if offline). Map images carefully (`vehicle.images[0]` if present, or clean placeholder fallback).
- **Backoffice Tab (`Flotte & Catégories`):** KPI strip + Vehicle CRUD + Category CRUD.

### C. Agence & Points de Retrait Service (`src/app/agences/`)
- **`agence-api.service.ts` ALREADY EXISTS** — keep all its verified methods intact!
- **Add / verify in `AgenceApiService`:** `GET /api/agences/{id}/vehicules-disponibles` (calls `vehicule-service` via OpenFeign!) and `GET /api/agences/statistiques`.
- **Refactor cleanly:**
  - **Front-Office (`/agences`):** Public showroom, search/filter, opening status, OSRM tracking/map, available fleet per agency (`GET` endpoints only — remove/hide admin create/edit/delete buttons from the public view).
  - **Backoffice Tab (`Agences & Points` — `ADMIN`):** Network statistics + Create/Edit/Delete Agency & Pickup Points (`POST/PUT/PATCH/DELETE /api/agences/**` and `/api/agences/{agenceId}/points/**`).

### D. Utilisateur & Profil Service (`src/app/utilisateurs/`)
- *(Remember: Keep Spring Boot user/profile management separate from Keycloak auth! Do NOT replace Wissal's forms with Keycloak registration.)*
- **`User`:** `{ idUser?: number, nom, prenom, email, telephone?, adresse?, dateInscription?, statut?, keycloakId?, role? }`
- **`Profil`:** `{ idProfil?: number, user?: { idUser }, numeroPermis, dateObtentionPermis?, dateExpirationPermis?, paysDelivrance?, statutVerification?, motifRejet?, dateVerification? }`
- **`CaptchaChallengeResponse`:** `{ captchaId, question, expiresInSeconds }`
- **`ChatbotResponse`:** `{ intent, reply, timestamp }`
- **`EligibiliteLocationResponse`:** `{ idUser, idProfil, eligible, scoreConfiance, statutCompte, statutKyc, dateExpirationPermis, motif }`
- **Endpoints:**
  - `GET /api/users` | `GET /api/users/{id}` | `GET /api/users/search?nom=&email=` | `POST /api/users` | `PUT /api/users/{id}`
  - `DELETE /api/users/{id}` | `PUT /api/users/{id}/bloquer` | `PUT /api/users/{id}/activer` (**all 3 are `ADMIN` only**)
  - `GET /api/profils` | `GET /api/profils/user/{userId}` | `POST /api/profils` | `PUT /api/profils/{id}` | `GET /api/profils/{id}/permis-valide` | `POST /api/profils/{id}/verifier-kyc` | `GET /api/profils/user/{userId}/eligibilite-location` | `POST /api/profils/controler-expirations?joursAlerte=30`
  - `GET /api/users/captcha/generate` | `POST /api/users/captcha/verify` (`{ captchaId, answer }`) | `POST /api/users/chatbot/ask` (`{ userId, message }`)
- **Front-Office (`/utilisateurs`):** Replace static form in `drive-page.html` with interactive Client Profile & Driver License registration + Math Captcha widget + Eligibility check + floating/embedded DriveAway Support Chatbot.
- **Backoffice Tab (`Utilisateurs & KYC` — `ADMIN`):** User search table, **Bloquer / Activer / Supprimer** buttons, KYC verify & Expiration check report.

### E. Reservation, Contrats, Options, Attente & Flotte (`src/app/reservations/`)
- **`ReservationRequest`:** `{ clientId: number, vehiculeId: number, agenceRetraitId: number, agenceRetourId?: number, dateDebut: 'YYYY-MM-DD', dateFin: 'YYYY-MM-DD', prixJournalier: number }`
- **`ReservationResponse`:** `{ idReservation, clientId, vehiculeId, agenceRetraitId, agenceRetourId, dateReservation, dateDebut, dateFin, prixJournalier, montantEstime, fraisAllerSimple, montantOptions, fraisAnnulation, motifAnnulation, statut, vehiculeIdInitial, dateSurclassement }`
- **Endpoints:**
  - **Client:** `POST /api/reservations` | `GET /api/reservations?clientId=` | `GET /api/reservations/client/{clientId}/en-cours` | `GET /api/reservations/disponibilite?vehiculeId=&dateDebut=&dateFin=` | `PATCH /api/reservations/{id}/annulation` | `PATCH /api/reservations/{id}/prolongation`
  - **Contracts & OTP:** `POST /api/reservations/contrats` | `GET /api/reservations/{reservationId}/contrat` | `GET /api/reservations/contrats/{id}/pdf` (`blob`) | `POST /api/reservations/contrats/{id}/signature/code` | `POST /api/reservations/contrats/{id}/signature` | `GET /api/reservations/contrats/verifier/{code}`
  - **Options & Waiting List:** `GET /api/reservations/options/catalogue` | `PUT /api/reservations/{id}/options` | `POST /api/reservations/attente` | `GET /api/reservations/attente`
  - **Admin (`ADMIN`):** `PATCH /api/reservations/{id}/confirmation` | `DELETE /api/reservations/{id}` | `GET /api/reservations/contrats/en-retard` | `GET /api/reservations/contrats/chiffre-affaires` | `GET /api/reservations/flotte/agences` | `GET /api/reservations/flotte/transferts` | `GET /api/reservations/statistiques/resume`
- **Front-Office (`/reservations`):** Replace `demoBooking` with real vehicle/agency selectors (loaded from `/api/vehicules` & `/api/agences`), real booking creation, client reservations list, contract creation + PDF download + OTP signature.
- **Backoffice Tab (`Réservations & Contrats` — `ADMIN`):** Reservations management (Confirm/Cancel/Delete), Overdue contracts & Revenue cards, Fleet rebalancing table (`agences` & `transferts`).

### F. Facturation, Cautions & Paiements (`src/app/facturation/`)
- **CRITICAL Field Names (verified from Java `Input.java` & `Invoice.java`):**
  - `GET /api/factures/vehicules` returns `Vehicle[]`: `{ id: "vehicule-1", modele, prix, image, immatriculation }`.
  - **`Input` (`POST /api/factures` & `PUT /api/factures/{id}`):** `{ email: string, vehicule: string /* e.g. "vehicule-1" */, jours?: number, cautionId?: number, depart?: 'YYYY-MM-DD', retour?: 'YYYY-MM-DD' }` *(Provide either `jours` OR `depart`+`retour`, valid 1..365 days).*
  - **`Invoice`:** `{ id, numero, email, modele, date, jours, prix, total, solde, emailStatut, caution, cautionId, operations, depart, retour }`
  - **`Stats`:** `{ factures, reglees, total, cautions, solde }`
  - **`Deposit` (`POST /api/cautions`):** `{ vehicule: string, montant: number }` -> `Advance`: `{ id, modele, montant, date, factureId }`
  - **`CashPayment` (`POST /api/factures/{id}/paiements/especes`):** `{ montant: number, reference: string /* valid UUID e.g. crypto.randomUUID() */ }`
  - **`Checkout` (`POST /api/factures/{id}/checkout`):** `{ url: string }`
- **Endpoints:**
  - **Client/Admin:** `GET /api/factures/vehicules`, `GET /api/factures?q=`, `GET /api/factures/{id}`, `POST /api/factures`, `GET /api/factures/{id}/pdf` (`blob`), `POST /api/factures/{id}/checkout`, `POST /api/factures/{id}/paiements/especes`, `POST /api/factures/{id}/paiements/verifier`, `GET /api/cautions`, `POST /api/cautions`.
  - **Admin Only (`ADMIN`):** `GET /api/factures/stats`, `PUT /api/factures/{id}`, `DELETE /api/factures/{id}`.
- **Front-Office (`/facturation`):** Upgrade `test-facturation.html` into Angular — create invoice from vehicle catalogue, view balance (`solde`), pay cash (with auto-generated UUID) or Stripe checkout, manage cautions, download PDF.
- **Backoffice Tab (`Facturation & Paiements` — `ADMIN`):** 4-card metrics strip (`Stats`), search/filter table, edit/delete invoice, view cautions.

### G. Maintenance & Immobilisations (`src/app/maintenance/` — `ADMIN` Only!)
- **ALL `/api/maintenance/**` routes require `ADMIN` in Gateway.**
- **`InterventionRequestDTO`:** `{ vehiculeId: number, type: 'PREVENTIVE'|'CURATIVE'|'CORRECTIVE'|'VIDANGE'|'FREINS'|'PNEUS'|'MOTEUR', statut?: 'PLANIFIEE'|'EN_COURS'|'TERMINEE'|'ANNULEE', dateIntervention?: string, kilometrage?: number, coutTotal?: number, garageNom?: string, pieces?: Array<{ reference, designation, quantite, prixUnitaire }> }`
- **`Immobilisation` POST body:** `{ vehiculeId: number, motif: string, dateFinPrevue?: string }`
- **Endpoints:**
  - Interventions: `GET /api/maintenance/interventions`, `POST /api/maintenance/interventions`, `PATCH /api/maintenance/interventions/{id}`, `DELETE /api/maintenance/interventions/{id}`, `GET /api/maintenance/interventions/dashboard`, `GET /api/maintenance/interventions/tco/{vehiculeId}`
  - Immobilisations: `GET /api/maintenance/immobilisations`, `POST /api/maintenance/immobilisations`, `PATCH /api/maintenance/immobilisations/{id}/lever` (triggers RabbitMQ -> MongoDB notification!), `DELETE /api/maintenance/immobilisations/{id}`
- **Front-Office (`/maintenance`):** Replace the old fake form with a crisp informational card + **"Accéder au Backoffice Maintenance"** button (opens `/backoffice` for `ADMIN` or prompts Admin login).
- **Backoffice Tab (`Maintenance & Immobilisations` — `ADMIN`):** Interventions CRUD + Immobilizations table with prominent **"Lever l'immobilisation"** button + Vehicle TCO check.

### H. Notification Service (`src/app/notifications/` — MongoDB + Python Flask)
- **Endpoints:**
  - `GET /api/notifications` (supports optional `?statut=`, `?sourceService=`, `?type=`) -> `Array<{ id, destinataire, titre, message, type, canal, sourceService, statut, createdAt }>`
  - `GET /api/notifications/stats`
  - `PATCH /api/notifications/{id}/lue` (`CLIENT` or `ADMIN`)
  - `POST /api/notifications`, `DELETE /api/notifications/{id}` (`ADMIN` only)

---

## 6. Complete Team Module Matrix (Everything Astra Must Cover Across All 6 Members)

Because Astra is building the unified Frontend for the entire team at once, verify that **every teammate's module** is wired into BOTH the Front-Office and the Universal `/backoffice` (or Admin-only where required):

| Owner | Backend Service | Front-Office (`/` & module route) | Universal Backoffice (`/backoffice` tab — `ADMIN` only) |
|---|---|---|---|
| **Achref** | `vehicule-service` + `api-gateway` + `keycloak` | Shared Auth (`keycloak-js`, `authInterceptor`, `adminGuard`), Guest-vs-Signed-In UX, live public Fleet & Categories (`/vehicules` + homepage) | **Tab 1:** `Gateway & Eureka Live` (`/api/gateway/status`, `/api/gateway/logs`, Swagger/Eureka links)<br>**Tab 2:** `Flotte & Catégories` CRUD + upload |
| **Mahmoud** | `agence-service` | Clean public `/agences` view (list, filters, OSRM map, `GET /api/agences/{id}/vehicules-disponibles`) — hide/move Admin CRUD buttons out of public UI | **Tab 3:** `Agences & Points` (`GET /api/agences/statistiques` + Agency & Pickup Point CRUD moved cleanly here) |
| **Wissal** | `utilisateur-service` | Sign-In Gate + `/utilisateurs` (`POST /api/users`, `Profil` + license/KYC check, Math Captcha, Eligibility, Chatbot — separate from Keycloak login!) | **Tab 4:** `Utilisateurs & KYC` (Search, `Bloquer`, `Activer`, `Supprimer`, `controler-expirations`) |
| **Nouha** | `reservation-service` | Sign-In Gate + `/reservations` (real booking `POST /api/reservations`, availability check, client history, cancel/extend, options, waiting list, contract + PDF download + OTP e-signature) | **Tab 5:** `Réservations & Contrats` (`confirmer`, `DELETE`, `contrats/en-retard`, `chiffre-affaires`, `flotte/agences`, `flotte/transferts`, `statistiques/resume`) |
| **Malek** | `facturation-service` | Sign-In Gate + `/facturation` (replacing `test-facturation.html` in Angular: create invoice from `/api/factures/vehicules`, view balance `solde`, cash payment with UUID + Stripe checkout, Cautions, PDF download) | **Tab 6:** `Facturation & Paiements` (`GET /api/factures/stats` 4-KPI strip + Invoices edit/delete + Cautions table) |
| **Farah** | `maintenance-service` | Clean informational `/maintenance` card prompting/linking `ADMIN` users to `/backoffice` (no broken public forms calling `ADMIN`-only routes) | **Tab 7:** `Maintenance & Immobilisations` (Interventions CRUD, Dashboard/TCO + Immobilizations with **"Lever l'immobilisation"** button) |
| **Common** | `notification-service` (Flask + MongoDB) | **Side Notification Bell Icon** in header (visible when signed in) + **Slide-Over Side Drawer** (`GET /api/notifications`, filter by read/source, `PATCH /{id}/lue`, `DELETE` for `ADMIN`) | *(Also accessible globally from header side drawer while inside `/backoffice`)* |

---

## 7. Mandatory Astra Self-Review Checklist Before Malek Pushes

Before telling Malek "we are done", Astra MUST verify **every single item below**:
1. **API Contract Audit:** Compare every TypeScript model & HTTP call against Section 5 above (especially `idVehicule`, `idUser`, `idReservation`, `montantEstime`, `Invoice.total` / `Invoice.solde`, `Input.vehicule = "vehicule-1"`, `CashPayment.reference` UUID, and `ADMIN` guards on restricted routes).
2. **Guest vs. Auth & Side Drawer Audit:** Verify homepage + `/vehicules` + `/agences` work for guests, `/reservations`, `/facturation`, `/utilisateurs` prompt sign-in cleanly for guests, `/backoffice` blocks non-`ADMIN`, and the Notification Bell side icon + drawer appears on the header side only when signed in.
3. **No Hardcoded Hosts:** Grep `Frontend/DriveAway/src` for `localhost:808` / `127.0.0.1:808` -> **0 matches** in API services (only `/api/...` and `/uploads/...`; Keycloak auth URL is cleanly isolated in `auth` config `http://localhost:8089`).
4. **Resilience Offline (No Docker on Malek's PC):** Verify that `ng serve` / `npm start` renders the home page, vehicles, agencies, and night-mode cleanly with zero unhandled runtime crashes even when backend/Keycloak aren't running on Malek's laptop.
5. **Typecheck, Production Build & Tests:**
   - `npx tsc --noEmit` -> **0 errors**
   - `npm run build` -> **0 errors** (watch production bundle budgets in `angular.json`: `maximumError: 1MB`, `anyComponentStyle maximumError: 8kB` — keep shared styles in `src/styles.css`!)
   - `npm test` -> **all tests pass** (and `provideHttpClient()` / optional Auth mocks don't break `app.spec.ts` or `agences-module.spec.ts`!).
6. **Clean Git Diff:** `git status` shows changes ONLY inside `Frontend/DriveAway/`.

---

## 8. Mandatory Final Handoff Report (Astra Must Print This for Malek to Send Back to Achref)

Once all work & checks in Section 7 pass, Astra MUST output a structured report covering every step from `git reset` to push so Malek can paste it straight back to Achref:

```markdown
### Astra Final Frontend Report (For Achref Docker Verification)
1. **Git State:** Starting commit (`git rev-parse HEAD` after `reset --hard origin/main`), branch pushed (`front-complete`), final commit hash, and `git diff --stat origin/main` confirming ONLY `Frontend/DriveAway/` was touched.
2. **Files Created & Modified:** Grouped by `auth/`, `backoffice/`, `notifications/`, `vehicules/`, `agences/`, `utilisateurs/`, `reservations/`, `facturation/`, `maintenance/`, and shared files (`styles.css`, `app.*`, `drive-page.*`, `proxy.conf.json`, `package.json`).
3. **Guest / Auth / Notification UX Implemented:** Confirm how guests vs `CLIENT` vs `ADMIN` behave on each route and how the header Notification side icon & slide-over drawer work.
4. **Build & Test Results (Actual Command Outputs):** Exact terminal results of `npx tsc --noEmit`, `npm run build` (including bundle sizes), and `npm test` (`X passed / 0 failed`).
5. **Known Assumptions / Items to Test Live in Docker:** Exact routes/flows Achref should click through once `docker compose up -d --build frontend` finishes (Keycloak login, Gateway Live, all 7 Backoffice tabs, MongoDB notification mark-read, MySQL Reservation + Invoice creation).
```
