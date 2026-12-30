# DriveAway — Plateforme Distribuée de Location de Véhicules

Plateforme microservices de gestion et de réservation de location de voitures réalisée dans le cadre du module **Applications Web Distribuées (AWD · MT-41)** — ESPRIT (2026–2027).

![Architecture Réelle Finale DriveAway (14 conteneurs Docker)](Documentation/Diagrams/DriveAway_Architecture_ESPRIT_Slide.jpg)

> Schémas complémentaires : [Vue détaillée Edge / Sécurité / Discovery](Documentation/Diagrams/DriveAway_Architecture_Finale.jpg) · [Flux synchrones (OpenFeign) & asynchrones (RabbitMQ)](Documentation/Diagrams/DriveAway_Architecture_Communications.jpg) · [Diagrammes de séquence](Documentation/Diagrams/SEQUENCE_DIAGRAMS.md)

---

## Table des matières

1. [Équipe & Répartition des Microservices](#1-équipe--répartition-des-microservices)
2. [Architecture Technique & Communications](#2-architecture-technique--communications)
3. [Conformité aux Ateliers & Grille d'Évaluation (Validation 2)](#3-conformité-aux-ateliers--grille-dévaluation-validation-2)
4. [Prérequis & Configuration (`.env`)](#4-prérequis--configuration-env)
5. [Déploiement Complet avec Docker Compose (Recommandé)](#5-déploiement-complet-avec-docker-compose-recommandé)
6. [Exécution Locale sans Docker (Développement)](#6-exécution-locale-sans-docker-développement)
7. [Aperçu de l'Application & Portails Web (Captures Réelles)](#7-aperçu-de-lapplication--portails-web-captures-réelles)
8. [Guide de Test & Validation de Bout en Bout](#8-guide-de-test--validation-de-bout-en-bout)
9. [Portails Web, Consoles BDD, Swagger Unifié & Identifiants](#9-portails-web-consoles-bdd-swagger-unifié--identifiants)
10. [Structure du Dépôt & Livrables (`v2.0`)](#10-structure-du-dépôt--livrables-v20)

---

## 1. Équipe & Répartition des Microservices

| Membre | Service / Composant | Port | Base de données | Responsabilités principales |
| :--- | :--- | :---: | :--- | :--- |
| **Achref Reguiai** | `vehicule-service` + Infra (`eureka-server`, `api-gateway`, Docker, Keycloak Realm, Unified Frontend Shell) | `8087` / `8761` / `8080` | H2 (`vehiculedb`) | CRUD Véhicules & Catégories, upload médias, filtres/pagination multi-critères, Backoffice Admin & Toggle Front/Back, LoadBalancer (`Random` sur véhicules), Circuit Breaker, Sécurité Gateway JWT |
| **Wissal Hamraoui** | `utilisateur-service` | `8081` | H2 (`userdb`) | Comptes utilisateurs, synchronisation Keycloak & Google Sign-In, profil conducteur KYC/permis, Captcha anti-bot, chatbot assistant |
| **Nouha Bel Hadj Maouia** | `reservation-service` | `8082` | MySQL (`reservation_db`) | Réservations anti-conflits, contrats PDF + QR Code, liste d'attente, options/surclassements, calendrier tarifaire, statistiques & Recommandation IA **Gemini Top 3** |
| **Malek Abdnbei Dadi** | `facturation-service` | `8083` | MySQL (`driveaway`) | Factures PDF, cautions, paiements espèces idempotents (UUID) & Stripe Checkout Sandbox, envoi e-mail automatique |
| **Mahmoud Arfaoui** | `agence-service` | `8085` | H2 (`agencedb`) | Réseau d'agences, points de retrait/restitution, horaires, proximité GPS, suivi de flotte, Prometheus/Grafana & CI GitHub Actions |
| **Farah Jemmali** | `maintenance-service` | `8086` | H2 (`maintenancedb`) | Interventions techniques, immobilisations véhicule via RabbitMQ, demandes client, TCO, plans/alertes, devis garages OSM & Open-Meteo, ordres de réparation PDF/QR |
| **Groupe (Commun)** | `notification-service` | `8088` | MongoDB (`driveaway_notifications`) | Microservice polyglotte **Python 3.12 / Flask** consommateur RabbitMQ, persistance MongoDB, API REST & enregistrement Eureka |

---

## 2. Architecture Technique & Communications

```text
                        ┌──────────────────────────────────────────────┐
                        │         Frontend Angular 21 (:4200)          │
                        │  Front-Office Client  ◀─▶  Backoffice Admin  │
                        │   (Appels HTTP exclusivement via /api/**)    │
                        └──────────────────────┬───────────────────────┘
                                               │ Reverse Proxy Nginx (/api, /realms)
                        ┌──────────────────────▼───────────────────────┐
                        │     Spring Cloud API Gateway (:8080)         │
                        │  JWT OAuth2 Resource Server · RBAC · CORS    │
                        │  Discovery Locator · LoadBalancer · CB       │
                        └────────┬─────────────┬──────────────┬────────┘
                                 │             │              │
         ┌───────────────────────▼──┐    ┌─────▼──────┐    ┌──▼─────────────────────────┐
         │   Netflix Eureka (:8761) │    │  Keycloak  │    │  RabbitMQ Broker (:5672)   │
         │   Registre dynamique     │    │  (:8089)   │    │  Queues durables AMQP      │
         └──────────────────────────┘    └────────────┘    └────────────────────────────┘
```

### Communications Synchrones (OpenFeign + LoadBalancer + Resilience4j)
Tous les appels inter-services synchrones passent par **nom de service Eureka** (aucune URL codée en dur) avec fallback en cas d'indisponibilité :
- **`reservation-service`** → `VehiculeClient` (`VEHICULE-SERVICE` + `VehiculeClientFallbackFactory`), `AgenceClient` (`AGENCE-SERVICE`), `UserClient` (`UTILISATEUR-SERVICE`).
- **`facturation-service`** → `VehiculeClient` (`VEHICULE-SERVICE` + fallback), `ReservationClient` (`RESERVATION-SERVICE`).
- **`agence-service`** → `VehiculeClient` (`VEHICULE-SERVICE` + `VehiculeClientFallbackFactory`) : filtre la flotte réellement stationnée dans chaque agence / point de retrait.
- **`maintenance-service`** → `VehiculeClient` (`VEHICULE-SERVICE`), `AgenceClient` (`AGENCE-SERVICE`), `ReservationClient` (`RESERVATION-SERVICE` + Resilience4j).

### Communications Asynchrones (RabbitMQ)
- Queues déclarées et consommées : `notification.user`, `vehicule.queue`, `vehicule.immobilise`, `location.terminee`, `agence.queue`, `paiementQueue`, `reservation.events`.
- Exemples de flux :
  - Création/levée d'immobilisation dans `maintenance-service` → mise à jour véhicule & publication vers `notification-service` (persistance MongoDB).
  - Confirmation de paiement dans `facturation-service`, création de réservation dans `reservation-service`, création de compte dans `utilisateur-service`, ajout véhicule dans `vehicule-service` → notifications centralisées dans `driveaway_notifications`.

---

## 3. Conformité aux Ateliers & Grille d'Évaluation (Validation 2)

| Critère | Couverture dans DriveAway | Améliorations / Valeur ajoutée au-delà des ateliers |
| :--- | :--- | :--- |
| **1. Microservices** | 6 microservices Spring Boot 3.2.5 (Java 17) en couches, bases isolées (H2 / MySQL), DTOs `record`, gestion d'erreurs RFC 7807/9457 | Pagination multi-critères, génération PDF/QR Code, intégrations Stripe, Open-Meteo, OSM |
| **2. Documentation Gateway** | Portail Swagger unifié à `http://localhost:8080/swagger-ui.html` regroupant les 7 specs `/<service>/v3/api-docs` | Schéma de sécurité **`bearerAuth` (HTTP Bearer JWT)** configuré sur **l'ensemble des 7 services** + serveur relatif `/` |
| **3. Contribution Git** | Branches dédiées par module + historique de commits structurés + `main` intégré & tag `v2.0` | Tests automatisés CI avant intégration |
| **5. Valeur ajoutée** | Prometheus + Grafana (`--profile monitoring`), CI GitHub Actions (`.github/workflows/ci-agence-service.yml`), images prêtes Docker Hub / KillerCoda (`${DOCKERHUB_USER}`), parcours unifié **Réservation → Facturation**, envoi d'e-mails SMTP (inscription, connexion Google, factures PDF) | **Recommandation IA Gemini Top 3**, **Dashboard live API Gateway** (`:8080/`), **Cercles statistiques temps réel par microservice** (`/backoffice`), **Circuit Breaker** `vehiculeCB`, **Chatbot client**, **Captcha** |
| **6. Spring Cloud** | Eureka (`:8761`) + Spring Cloud Gateway (`:8080`) avec routes `lb://` et Discovery Locator activé | LoadBalancer **Random** sur `VEHICULE-SERVICE`, **Round-Robin** par défaut, `LoggingLoadBalancerDelegate` + `LoggingGlobalFilter` |
| **7. Sécurité Keycloak** | Keycloak `26.8.2` (`:8089`), realm exporté [driveaway-realm.json](Documentation/keycloak/driveaway-realm.json), rôles `ADMIN` et `CLIENT`, clients `driveaway-frontend` (PKCE S256) & `driveaway-gateway` | Validation JWT **Double Défense** (API Gateway **et** Resource Servers Spring Boot `vehicule`, `agence`, `facturation`, `maintenance`), inscription via `/api/auth/register` & `/api/auth/google`, blocage `401` anonyme et `403` rôle non autorisé |
| **8. Communication MS** | Synchrone OpenFeign + fallback/Resilience4j ; Asynchrone RabbitMQ (`:5672` / `:15672`) | Propagateur JWT Feign (`FeignAuthConfig`) sur `reservation-service` et `maintenance-service` |
| **9. Docker / Compose** | 1 fichier `docker-compose.yml` orchestrant les **14 conteneurs**, réseau bridge `driveaway-net`, volumes persistants (`mysql-data`, `mongo-data`, `rabbitmq-data`, `grafana-data`), `healthcheck` & `depends_on` ordonnancés | Import automatique du realm Keycloak au démarrage ; images multi-stage légères (Temurin 17 JRE Alpine, Node 24 + Nginx Alpine, Python 3.12 Slim) |
| **10. MS Partagé** | `notification-service` en **Python 3.12 / Flask + MongoDB + Pika + py-eureka-client**, enregistré dans Eureka (`NOTIFICATION-SERVICE`), exposé/sécurisé via Gateway (`/api/notifications/**`) | Cloche temps réel `<app-notifications />` isolée par utilisateur et rôle (timer de session + bouton « Tout effacer » persisté en MongoDB `clearedBy`) + spec OpenAPI 3.0.1 sur `/notification-service/v3/api-docs` |
| **11. Front-end & Démo** | Angular 21, appels API 100% relatifs via Nginx → Gateway (`/api/**`), authentification Keycloak | **Interface unifiée** : Front-Office complet + Backoffice Admin à `/backoffice` + bouton de bascule **Backoffice ↔ Front-office** réservé exclusivement aux comptes `ADMIN` |

---

## 4. Prérequis & Configuration (`.env`)

### Prérequis
- **Docker Desktop** (avec moteur WSL 2 actif sous Windows).
- Ports disponibles : `4200`, `8080`, `8081–8083`, `8085–8089`, `8761`, `3306`, `27017`, `5672`, `15672` (et `9090`, `3000` si profil `monitoring` activé).
- Pour le développement local hors Docker : **Java JDK 17**, **Node.js 20+** & npm, **Python 3.12+**, RabbitMQ / MySQL / MongoDB / Keycloak locaux.

### Variables d'environnement optionnelles (`DriveAway/.env`)
Créez un fichier `.env` à la racine du dépôt (déjà ignoré par `.gitignore` — **ne jamais commiter de clés API**) :

```env
# Recommandations IA (optionnel : sans clé, repli algorithmique déterministe actif)
GEMINI_API_KEY=votre_cle_gemini

# Paiement Stripe Test (optionnel : sans clé, factures/PDF/cautions/espèces actifs)
STRIPE_SECRET_KEY=sk_test_...
STRIPE_PUBLISHABLE_KEY=pk_test_...
STRIPE_WEBHOOK_SECRET=whsec_...

# Envoi d'e-mails SMTP (facturation PDF Stripe/espèces + bienvenue/Google utilisateur-service)
APP_MAIL_ENABLED=false
SMTP_HOST=smtp.gmail.com
SMTP_PORT=587
SMTP_USER=votre_email@gmail.com
SMTP_PASSWORD=mot_de_passe_application
MAIL_FROM=noreply@driveaway.tn
MAIL_STRIPE_ONLY=false

# Déploiement Docker Hub / KillerCoda (optionnel)
DOCKERHUB_USER=driveaway
```

> Pour la configuration détaillée de Stripe Sandbox et des e-mails de test, voir [Documentation/STRIPE_TEST.md](Documentation/STRIPE_TEST.md).

---

## 5. Déploiement Complet avec Docker Compose (Recommandé)

### 1. Cloner le dépôt et démarrer toute la plateforme (14 conteneurs)
```powershell
git clone https://github.com/malekdadi/DriveAway.git
cd DriveAway
git checkout main   # ou git checkout v2.0 pour la version figée Validation 2
docker compose up -d --build
```

### 2. Vérifier l'état des conteneurs et d'Eureka
```powershell
docker ps --format "table {{.Names}}\t{{.Status}}\t{{.Ports}}"
```
Attendre ~45–60 secondes puis vérifier que les **8 applications** apparaissent `UP` dans Eureka (`http://localhost:8761`) :
`API-GATEWAY`, `VEHICULE-SERVICE`, `UTILISATEUR-SERVICE`, `RESERVATION-SERVICE`, `FACTURATION-SERVICE`, `AGENCE-SERVICE`, `MAINTENANCE-SERVICE`, `NOTIFICATION-SERVICE`.

### 3. Activer le stack Monitoring optionnel (Prometheus + Grafana)
```powershell
docker compose --profile monitoring up -d
```
- **Prometheus :** `http://localhost:9090`
- **Grafana :** `http://localhost:3000` (`admin` / `admin`)

### 4. Arrêter / Réinitialiser la plateforme
```powershell
docker compose down          # Garde les volumes MySQL/Mongo/RabbitMQ
docker compose down -v       # Réinitialisation complète des données
```

### 5. Publication Docker Hub & Déploiement Cloud (KillerCoda)
```powershell
docker login
$env:DOCKERHUB_USER = "votre_pseudo_dockerhub"
docker compose build
docker compose push
```
Sur KillerCoda (Ubuntu), copier `docker-compose.yml` en retirant les blocs `build:` pour tirer directement les images depuis Docker Hub (`docker compose up -d`).

---

## 6. Exécution Locale sans Docker (Développement)

Respecter impérativement l'ordre de démarrage :

1. **Infrastructure locale :**
   - Démarrer MySQL (`3306`), MongoDB (`27017`), RabbitMQ (`5672` / `15672`)
   - Démarrer Keycloak sur `8089` via :
     ```powershell
     .\Documentation\keycloak\Run-Keycloak.cmd
     ```
2. **Eureka Server (`:8761`) :**
   ```powershell
   cd Backend\eureka-server
   .\mvnw.cmd spring-boot:run
   ```
3. **Microservices Backend** (dans des terminaux distincts, JDK 17 dans `JAVA_HOME`) :
   ```powershell
   cd Backend\vehicule-service     ; .\mvnw.cmd spring-boot:run   # :8087
   cd Backend\utilisateur-service  ; .\mvnw.cmd spring-boot:run   # :8081
   cd Backend\reservation-service  ; ..\vehicule-service\mvnw.cmd spring-boot:run # :8082
   cd Backend\facturation-service  ; ..\vehicule-service\mvnw.cmd spring-boot:run # :8083
   cd Backend\agence-service       ; .\mvnw.cmd spring-boot:run   # :8085
   cd Backend\maintenance-service  ; .\mvnw.cmd spring-boot:run   # :8086
   cd Backend\notification-service ; .\Run-Notification.cmd       # :8088 (Python Flask)
   ```
4. **API Gateway (`:8080`) :**
   ```powershell
   cd Backend\api-gateway
   .\mvnw.cmd spring-boot:run
   ```
5. **Frontend Angular (`:4200`) :**
   ```powershell
   cd Frontend\DriveAway
   npm install
   npm start
   ```

---

## 7. Aperçu de l'Application & Portails Web (Captures Réelles)

| Interface | Aperçu |
| :--- | :---: |
| **Front-Office Angular (`:4200`)** — Accueil public & recherche rapide multi-agences | ![Front-Office Accueil](Documentation/Screenshots/01_front_office_accueil.png) |
| **Catalogue Véhicules + Top 3 IA Gemini (`:4200/vehicules`, Client connecté)** | ![Catalogue Véhicules & Top 3 IA Gemini](Documentation/Screenshots/02_vehicules_gemini_top3_client.png) |
| **Backoffice Admin Universel (`:4200/backoffice`)** — 7 cercles temps réel par microservice + bascule Front/Back | ![Backoffice Admin Dashboard](Documentation/Screenshots/03_backoffice_stats_admin.png) |
| **API Gateway Live Dashboard (`:8080/`)** — Audit trafic, routes dynamiques & LoadBalancer | ![API Gateway Dashboard](Documentation/Screenshots/04_gateway_dashboard.png) |
| **Swagger UI Unifié (`:8080/swagger-ui.html`)** — 7 définitions OpenAPI + `bearerAuth` JWT | ![Swagger UI Unifié](Documentation/Screenshots/05_swagger_unifie.png) |
| **Netflix Eureka Registry (`:8761`)** — 8/8 instances enregistrées `UP` | ![Netflix Eureka Registry](Documentation/Screenshots/06_eureka_registry.png) |

---

## 8. Guide de Test & Validation de Bout en Bout

### A. Suites de tests automatisés (Unitaires & Intégration)

```powershell
# Backend Spring Boot (tous modules Java 17)
$env:JAVA_HOME = "C:\Program Files\JetBrains\IntelliJ IDEA 2025.2.1\jbr" # ou votre JDK 17
foreach ($svc in @("eureka-server","api-gateway","vehicule-service","utilisateur-service","facturation-service","agence-service","maintenance-service","reservation-service")) {
    Push-Location "Backend\$svc"
    if (Test-Path ".\mvnw.cmd") { .\mvnw.cmd test } else { ..\vehicule-service\mvnw.cmd test }
    Pop-Location
}

# Microservice commun Python
Push-Location Backend\notification-service
.\.venv\Scripts\python.exe -m pytest -q
Pop-Location

# Frontend Angular (Build production + Vitest)
Push-Location Frontend\DriveAway
npm run build
npx ng test --watch=false
Pop-Location
```

### B. Tests Sécurité Keycloak (`401` / `403` / `200`) via la Gateway

1. **Sans jeton (`401 Unauthorized`) :**
   ```powershell
   Invoke-WebRequest http://localhost:8080/api/reservations -UseBasicParsing
   Invoke-WebRequest http://localhost:8080/api/maintenance/interventions -UseBasicParsing
   ```
2. **Récupérer des jetons JWT `CLIENT` et `ADMIN` :**
   ```powershell
   $clientJwt = (Invoke-RestMethod -Method POST -Uri http://localhost:8089/realms/driveaway/protocol/openid-connect/token -Body "grant_type=password&client_id=driveaway-frontend&username=client&password=client123").access_token
   $adminJwt  = (Invoke-RestMethod -Method POST -Uri http://localhost:8089/realms/driveaway/protocol/openid-connect/token -Body "grant_type=password&client_id=driveaway-frontend&username=admin&password=admin123").access_token
   ```
3. **Vérifier `403 Forbidden` (rôle insuffisant) vs `200/201` (rôle autorisé) :**
   ```powershell
   # Un CLIENT est refusé (403) sur l'administration véhicules ou maintenance :
   Invoke-WebRequest http://localhost:8080/api/maintenance/interventions -Headers @{ Authorization = "Bearer $clientJwt" } -UseBasicParsing

   # Un CLIENT crée une demande d'entretien (201) et obtient les recommandations IA (200) :
   Invoke-WebRequest http://localhost:8080/api/maintenance/client-requests -Headers @{ Authorization = "Bearer $clientJwt" } -UseBasicParsing

   # Un ADMIN est autorisé (200) sur /api/gateway/status et /api/maintenance/interventions :
   Invoke-WebRequest http://localhost:8080/api/gateway/status -Headers @{ Authorization = "Bearer $adminJwt" } -UseBasicParsing
   ```

### C. Tests OpenAPI / Swagger Unifié + Bearer JWT
1. Ouvrir `http://localhost:8080/swagger-ui.html`.
2. Choisir n'importe quel des **7 microservices** dans la liste déroulante **Select a definition**.
3. Cliquer sur **Authorize**, coller `$adminJwt` (ou `$clientJwt`) dans `bearerAuth`, puis exécuter une requête protégée.

### D. Preuve Load Balancing Multi-Instances & Circuit Breaker
1. Lancer une 2e instance de `vehicule-service` (port `8097` hors Docker, ou via `--scale` / instance locale connectée à Eureka) et vérifier son apparition dans `http://localhost:8761`.
2. Appeler plusieurs fois `GET http://localhost:8080/api/vehicules` et observer la distribution **Random** dans `http://localhost:8080/` (`Live Request Audit Stream`) et les logs Gateway.
3. Arrêter `vehicule-service` et appeler `GET http://localhost:8080/api/vehicules` : le Circuit Breaker `vehiculeCB` renvoie la réponse de repli `forward:/fallback/vehicules`.

### E. Preuve Asynchrone RabbitMQ → MongoDB
1. Authentifié en `ADMIN`, créer une immobilisation (`POST http://localhost:8080/api/maintenance/immobilisations`).
2. Vérifier sur `http://localhost:15672` (`guest`/`guest`) le passage du message dans les queues RabbitMQ, la mise à jour automatique du statut du véhicule à `EN_MAINTENANCE`, et l'enregistrement de la notification sur `GET http://localhost:8080/api/notifications` (persistée dans MongoDB) ainsi que dans la cloche du Frontend Angular.

---

## 9. Portails Web, Consoles BDD, Swagger Unifié & Identifiants

| Interface | URL | Identifiants / Accès |
| :--- | :--- | :--- |
| **Application Web Front-Office** | `http://localhost:4200` | Public · Client : `client` / `client123` (ou Google Sign-In / Inscription Captcha) |
| **Backoffice Admin Universel** | `http://localhost:4200/backoffice` | Admin : `admin` / `admin123` (bouton **Backoffice ↔ Front-office** visible pour `ADMIN`) |
| **API Gateway Dashboard** | `http://localhost:8080/` | Trafic temps réel, routes dynamiques, LoadBalancer (`admin` / `admin123`) |
| **Swagger UI Unifié** | `http://localhost:8080/swagger-ui.html` | Tous les 7 microservices + Bearer JWT (`Authorize`) |
| **Netflix Eureka Registry** | `http://localhost:8761` | Registre de découverte (8 services `UP`) |
| **RabbitMQ Management** | `http://localhost:15672` | `guest` / `guest` |
| **Keycloak Admin Console** | `http://localhost:8089` | `admin` / `admin` *(realm `driveaway`)* |
| **Console H2 `vehicule-service`** | `http://localhost:8087/h2-console` | JDBC : `jdbc:h2:mem:vehiculedb` · User `sa` · Password vide (`web-allow-others=true`) |
| **Console H2 `agence-service`** | `http://localhost:8085/h2-console` | JDBC : `jdbc:h2:mem:agencedb;DB_CLOSE_DELAY=-1` · User `sa` · Password vide (`web-allow-others=true`) |
| **Console H2 `maintenance-service`** | `http://localhost:8086/h2-console` | JDBC : `jdbc:h2:mem:maintenancedb` · User `sa` · Password vide (`web-allow-others=true`) |
| **Console H2 `utilisateur-service`** | `http://localhost:8081/h2-console` | JDBC : `jdbc:h2:mem:userdb` · User `sa` · Password vide (`web-allow-others=true`) |
| **MySQL 8.0 (`reservation_db`, `driveaway`)** | `localhost:3306` (`docker exec -it driveaway-mysql mysql -u root -pdriveaway`) | User `root` · Password `driveaway` |
| **MongoDB 7 (`driveaway_notifications`)** | `localhost:27017` (`docker exec -it driveaway-mongodb mongosh driveaway_notifications`) | Collection `notifications` (MongoDB Compass : `mongodb://localhost:27017`) |
| **Prometheus / Grafana** *(optionnel)* | `:9090` / `:3000` | Lancer avec `--profile monitoring` (`admin` / `admin`) |

---

## 10. Structure du Dépôt & Livrables (`v2.0`)

```text
DriveAway/
├── Backend/
│   ├── eureka-server/                 # Discovery Server Spring Cloud Netflix (:8761)
│   ├── api-gateway/                   # Spring Cloud Gateway + JWT RBAC + LoadBalancer + Resilience4j (:8080)
│   ├── vehicule-service/              # Microservice Véhicules & Catégories — H2 (:8087)
│   ├── utilisateur-service/           # Microservice Utilisateurs, KYC & Captcha — H2 (:8081)
│   ├── reservation-service/           # Microservice Réservations, Contrats QR & IA Gemini — MySQL (:8082)
│   ├── facturation-service/           # Microservice Factures PDF, Cautions & Stripe — MySQL (:8083)
│   ├── agence-service/                # Microservice Agences, Points & Tracking — H2 (:8085)
│   ├── maintenance-service/           # Microservice Interventions, Immobilisations & TCO — H2 (:8086)
│   └── notification-service/          # Microservice Commun Python/Flask + MongoDB + RabbitMQ (:8088)
├── Frontend/
│   └── DriveAway/                     # Application Angular 21 (Front-Office + Backoffice Admin + Nginx)
├── Docker/
│   ├── mysql-init/                    # Initialisation des schémas MySQL (reservation_db, driveaway)
│   ├── prometheus/                    # Scrape configuration Prometheus
│   └── grafana/                       # Datasource Prometheus pré-configuré
├── Documentation/
│   ├── Diagrams/
│   │   ├── DriveAway_Architecture_Finale.jpg          # Diagramme d'architecture final (14 conteneurs)
│   │   ├── DriveAway_Architecture_ESPRIT_Slide.jpg    # Vue architecture conforme modèle ESPRIT
│   │   ├── DriveAway_Architecture_Communications.jpg  # Communications Sync (OpenFeign) & Async (RabbitMQ)
│   │   └── SEQUENCE_DIAGRAMS.md                       # Diagrammes de séquence des scénarios démontrés
│   ├── Screenshots/                                   # Captures réelles Front-Office, Backoffice, Gateway, Swagger, Eureka
│   ├── keycloak/
│   │   ├── driveaway-realm.json                       # Export officiel du realm Keycloak driveaway
│   │   └── Run-Keycloak.cmd                           # Script de lancement Keycloak local
│   ├── Presentation/                                  # Supports de présentation
│   ├── DriveAway_API_Gateway.postman_collection.json
│   └── STRIPE_TEST.md
├── .github/workflows/                 # CI GitHub Actions
└── docker-compose.yml                 # Orchestration complète 14 conteneurs (+ profil monitoring)
```
