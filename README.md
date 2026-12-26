# DriveAway

[Paiement Stripe Checkout en mode test — configuration Windows et scénarios de validation](Documentation/STRIPE_TEST.md)

**Plateforme distribuée de gestion et de réservation de location de voitures**  
*Module Applications Web Distribuées (AWD · MT-41) — Année 2026–2027 — ESPRIT*

---

## 📌 Présentation du Projet

DriveAway est une application Web complète conçue selon une architecture **microservices**. Elle modernise et sécurise l'ensemble de la chaîne de location de véhicules :

- Consultation en temps réel du catalogue de véhicules disponibles par agence et catégorie.
- Gestion des réservations, contrats PDF signés par OTP/QR, liste d'attente, options et surclassements.
- Automatisation des factures PDF, cautions et paiements (espèces et Stripe Sandbox).
- Gestion du réseau d'agences physiques, points de retrait/restitution et suivi de flotte.
- Suivi des interventions techniques, TCO, vidanges et immobilisation automatique des véhicules.
- Centralisation asynchrone des notifications utilisateurs via **RabbitMQ** et **MongoDB** (`notification-service` en Python/Flask).

---

## 👥 Équipe & Répartition des Microservices

| Membre | Service / Module | Port | Base de données | Rôle principal |
| :--- | :--- | :---: | :--- | :--- |
| **Wissal Hamraoui** | `utilisateur-service` | `8081` | H2 (`userdb`) | Utilisateurs, profils KYC, permis, captcha, chatbot |
| **Nouha Bel Hadj Maouia** | `reservation-service` | `8082` | MySQL (`reservation_db`) | Réservations, contrats PDF+QR, options, tarification, stats |
| **Malek Abdnbei Dadi** | `facturation-service` | `8083` | MySQL (`driveaway`) | Factures PDF, cautions, paiements espèces & Stripe |
| **Mahmoud Arfaoui** | `agence-service` | `8085` | H2 (`agencedb`) | Agences, points de retrait, horaires, proximité & tracking |
| **Farah Jemmali** | `maintenance-service` | `8086` | H2 (`maintenancedb`) | Interventions, immobilisations, TCO, garages proches |
| **Achref Reguiai** | `vehicule-service` + Infra | `8087` | H2 (`vehiculedb`) | Catalogue, catégories, médias + Eureka, Gateway, Keycloak, Docker |
| **Groupe (Commun)** | `notification-service` | `8088` | MongoDB (`driveaway_notifications`) | Microservice Python/Flask consommateur RabbitMQ & API REST |

---

## 🏛️ Architecture Technique Globale

- **Backend Java :** Java 17 · Spring Boot 3 · Spring Cloud Gateway (WebFlux) · Netflix Eureka · Spring Cloud LoadBalancer (`Random` / `Round-Robin`) · OpenFeign + Resilience4j CircuitBreaker
- **Microservice Avancé :** Python 3.12 · Flask · PyMongo · Pika · `py-eureka-client`
- **Sécurité :** Keycloak 26.8.2 (OAuth2 / OIDC PKCE `S256` + JWT RS256, rôles `CLIENT` et `ADMIN`)
- **Messagerie Asynchrone :** RabbitMQ (`notification.user`, `vehicule.immobilise`, `location.terminee`, `agence.queue`, `paiementQueue`)
- **Frontend :** Angular 21 (Front-Office client + Backoffice Admin Universel `/backoffice`) servi par Nginx
- **Conteneurisation :** Docker & Docker Compose (14 conteneurs)

---

## 🚀 Lancement Rapide avec Docker Compose (1 Commande)

Pré-requis : **Docker Desktop** démarré (ports libres : `4200`, `8080`, `8081–8083`, `8085–8089`, `8761`, `3306`, `27017`, `5672`, `15672`).

```powershell
docker compose up -d --build
```

Vérifier que les **14 conteneurs** sont démarrés (`healthy` pour l'infrastructure et les 8 services) :

```powershell
docker ps --format "table {{.Names}}\t{{.Status}}\t{{.Ports}}"
```

Pour tout arrêter :

```powershell
docker compose down
```

*(Pour développer ou tester **sans Docker** sur les postes coéquipiers, voir [Documentation/GUIDE_FINAL_EQUIPE_NO_DOCKER_ET_METIERS_AVANCES.md](Documentation/GUIDE_FINAL_EQUIPE_NO_DOCKER_ET_METIERS_AVANCES.md).)*

---

## 🌐 Accès & Documentation API

| Interface | URL | Rôle / Identifiants |
| :--- | :--- | :--- |
| **Application Web (Front-Office)** | `http://localhost:4200` | Public + Client (`client` / `client123`) |
| **Backoffice Admin Universel** | `http://localhost:4200/backoffice` | Admin (`admin` / `admin123`) |
| **Swagger Unifié (OpenAPI)** | `http://localhost:8080/swagger-ui.html` *(ou `:4200/swagger-ui.html`)* | Tous les microservices |
| **Dashboard API Gateway Live** | `http://localhost:8080/` | Trafic live, LoadBalancer & routes |
| **Netflix Eureka Registry** | `http://localhost:8761` | 8 services enregistrés `UP` |
| **RabbitMQ Management** | `http://localhost:15672` | `guest` / `guest` |
| **Keycloak Admin Console** | `http://localhost:8089` | `admin` / `admin` *(realm `driveaway`)* |

### Principales Routes API Exposées via Gateway (`http://localhost:8080`)

| Service | Préfixe REST | Accès |
| :--- | :--- | :--- |
| `vehicule-service` | `/api/vehicules/**`, `/api/categories/**` | `GET` public · écritures `ADMIN` |
| `agence-service` | `/api/agences/**` | `GET` public · écritures `ADMIN` |
| `utilisateur-service` | `/api/users/**`, `/api/profils/**` | `CLIENT` / `ADMIN` (`bloquer`, `activer`, `DELETE` = `ADMIN`) |
| `reservation-service` | `/api/reservations/**` | `CLIENT` / `ADMIN` (`confirmation`, `contrats`, stats = `ADMIN`) |
| `facturation-service` | `/api/factures/**`, `/api/cautions/**` | `CLIENT` / `ADMIN` (`PUT`/`DELETE`, `stats`, `GET /cautions` = `ADMIN`) |
| `maintenance-service` | `/api/maintenance/**` | `ADMIN` uniquement |
| `notification-service` | `/api/notifications/**` | `CLIENT` / `ADMIN` (`hello` public · `POST`/`DELETE` = `ADMIN`) |

---

## 📂 Structure du Dépôt

```text
DriveAway/
├── Backend/          # 8 microservices (Java 17 Spring Boot + Python Flask) + Eureka + Gateway
├── Frontend/         # Application Angular 21 (Front-Office + Backoffice Admin + Nginx proxy)
├── Docker/           # Scripts d'initialisation MySQL
├── Documentation/    # Guides d'architecture, tests sans Docker, Keycloak realm, Postman
└── docker-compose.yml
```
