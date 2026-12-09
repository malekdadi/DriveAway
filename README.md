# DriveAway

**Plateforme distribuée de gestion et de réservation de location de voitures**  
*Module MT-41 : Applications Web Distribuées (AWD) — Année universitaire 2026–2027 — ESPRIT*

---

## 📌 Présentation du Projet

**DriveAway** est une application Web complète conçue selon une architecture **microservices** (back-end distribué + front-end Web). Elle modernise et sécurise l'ensemble de la chaîne de location de véhicules :

* Consultation en temps réel du catalogue de véhicules disponibles par agence et catégorie.
* Gestion des réservations sans double réservation (moteur anti-surbooking).
* Automatisation des paiements, cautions et factures dématérialisées.
* Gestion du réseau d'agences physiques, des points de retrait et de restitution.
* Suivi des interventions techniques, révisions et immobilisation des véhicules en cas de panne.
* Notifications utilisateurs asynchrones (alertes et confirmations).

---

## 👥 Équipe du Projet & Répartition des Rôles

Chaque étudiant développe un microservice Spring Boot autonome avec sa propre base de données, documente ses endpoints REST (Swagger) et enregistre son service dans Eureka :

* **Wissal Hamraoui** — `utilisateur-service`
* **Achref Reguiai** — `vehicule-service`
* **Malek Abdnbei Dadi** — `reservation-service`
* **Nouha Bel Hadj Maouia** — `paiement-service`
* **Farah Jemmali** — `agence-service`
* **Mahmoud Arfaoui** — `maintenance-service`

**Travail commun du groupe :**
* Infrastructure partagée : **API Gateway** (Spring Cloud Gateway), **Service Discovery** (Netflix Eureka), **Config Server** et sécurité **Keycloak**.
* Microservice commun : `notification-user` (communication asynchrone via RabbitMQ).
* Conteneurisation globale avec **Docker & Docker Compose** et intégration du **Front-end Angular**.

---

## 🏛️ Architecture Technique Globale

* **Backend** : Java 17/21 · Spring Boot 3 · Spring Data · OpenFeign (synchrone) · RabbitMQ (asynchrone) · Resilience4j
* **API Gateway** : Spring Cloud Gateway (point d'entrée unique et routage dynamique `lb://`)
* **Discovery & Observabilité** : Netflix Eureka · Spring Boot Actuator (`/health`, `/info`, `/metrics`)
* **Sécurité** : Keycloak (OAuth2 / OIDC · jetons JWT · RBAC)
* **Documentation API** : OpenAPI / Swagger (`springdoc-openapi-starter-webmvc-ui`)
* **Frontend** : Angular (Single Page Application consommant les API via l'API Gateway)
* **Bases de données** : Persistance polyglotte dédiée par microservice (*Database-per-Service* : H2, MySQL, MongoDB / PostgreSQL)
* **Conteneurisation** : Docker & Docker Compose

### Schéma d'Architecture Cible

```text
                        ┌──────────────────────────────────────────────────────────────┐
                        │                         DOCKER HOST                          │
                        │                                                              │
┌──────────────────┐    │   ┌─────────────────────────┐                                │
│                  │    │   │       API Gateway       │◄────► Keycloak (Auth / JWT)    │
│ Front-end        │◄──►│   │ (Spring Cloud Gateway)  │                                │
│ (Angular)        │    │   └───────────┬─────────────┘◄────► Eureka Server (Registre) │
└──────────────────┘    │               │                                              │
                        │     ┌─────────┼─────────┬──────────────┬─────────────┐       │
                        │     ▼         ▼         ▼              ▼             ▼       │
                        │  utilisateur vehicule reservation   paiement    maintenance  │
                        │   -service   -service   -service    -service     -service    │
                        │     │         │         │              │             │       │
                        │    (DB)      (DB)      (DB)           (DB)          (DB)     │
                        │                                                              │
                        │   agence-service ◄────► RabbitMQ ◄────► notification-user    │
                        └──────────────────────────────────────────────────────────────┘
```

---

## 📂 Structure du Dépôt

```text
DriveAway/
├── Backend/                  # Microservices Spring Boot et composants d'infrastructure
│   ├── eureka-server/        # Serveur de découverte (port 8761)
│   ├── config-server/        # Serveur de configuration centralisée
│   ├── api-gateway/          # Point d'entrée unique (Spring Cloud Gateway)
│   ├── utilisateur-service/  # Gestion des utilisateurs
│   ├── vehicule-service/     # Catalogue et état des véhicules
│   ├── reservation-service/  # Réservations et détection de conflits
│   ├── paiement-service/     # Paiements, cautions et facturation
│   ├── agence-service/       # Gestion des agences
│   ├── maintenance-service/  # Interventions, pièces, immobilisations & TCO (port 8086)
│   └── notification-user/    # Microservice commun de notifications (RabbitMQ)
├── Frontend/                 # Application Web cliente (Angular)
├── Documentation/            # Présentation (PPTX/PDF), diagrammes et dossiers techniques
├── docker-compose.yml        # Orchestration des conteneurs (services, BDD, RabbitMQ, Keycloak)
└── README.md                 # Présentation générale du projet
```

---

## 🔗 Description des API & Services Principaux

Toutes les requêtes externes passent par l'**API Gateway** (authentifiées par jeton JWT Keycloak).  
Chaque microservice expose sa documentation interactive Swagger sur `/swagger-ui.html` (et `/v3/api-docs`).

| Microservice | Port | Base de données | Endpoints principaux (préfixe) | Communication Inter-MS |
| :--- | :---: | :---: | :--- | :--- |
| `eureka-server` | `8761` | — | `/` (Dashboard Eureka) | Registre de tous les services |
| `api-gateway` | `8080` | — | `/api/**` | Routage dynamique `lb://` via Eureka |
| `utilisateur-service` | — | MySQL / H2 | `/api/utilisateurs/**` | Synchronisé avec Keycloak |
| `vehicule-service` | — | MySQL / H2 | `/api/vehicules/**` | Interrogé via OpenFeign |
| `reservation-service` | — | MySQL / H2 | `/api/reservations/**` | OpenFeign + RabbitMQ (`location.terminee`) |
| `paiement-service` | — | MySQL / H2 | `/api/paiements/**` | OpenFeign avec `reservation-service` |
| `agence-service` | — | MySQL / H2 | `/api/agences/**` | Gestion des agences |
| `maintenance-service` | `8086` | H2 / MongoDB | `/api/maintenance/**`, `/api/maintenance/immobilisations/**` | OpenFeign (`reservation-service`, `vehicule-service`) + RabbitMQ (`vehicule.immobilise`, `location.terminee`) |
| `notification-user` | `8087` | H2 (optionnel) | `/api/notifications/**` | Consumer RabbitMQ (`notification.user`, `vehicule.immobilise`) |

---

## 🚀 Lancement du Projet

### Option 1 : Via Docker Compose (recommandé)
```bash
docker-compose up --build -d
```

### Option 2 : En local (ordre de démarrage)
1. **Services d'infrastructure** :
   - Démarrer **RabbitMQ** (`localhost:5672`, interface Web `http://localhost:15672`).
   - Démarrer **Keycloak**.
   - Démarrer **`eureka-server`** (`http://localhost:8761`).
   - Démarrer **`config-server`** et **`api-gateway`**.
2. **Microservices métier** :
   - Démarrer **`notification-user`** (déclare les queues RabbitMQ).
   - Démarrer **`utilisateur-service`**, **`vehicule-service`**, **`reservation-service`**, **`paiement-service`**, **`agence-service`**, **`maintenance-service`**.
3. **Front-end Angular** :
   ```bash
   cd Frontend
   npm install
   ng serve
   ```
   Application accessible sur `http://localhost:4200`.

---

## 🧪 Tests & Observabilité

* **Actuator** : `GET /actuator/health`, `GET /actuator/info`, `GET /actuator/metrics` sur chaque microservice.
* **Swagger UI** : `http://localhost:<PORT>/swagger-ui.html` (ou portail unifié via l'API Gateway).
* **Tests automatisés** : `mvn test` dans chaque microservice (tests unitaires JUnit/Mockito et tests d'intégration).
