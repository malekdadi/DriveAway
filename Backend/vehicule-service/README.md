# 🚗 DriveAway — Vehicule & Categorie Service (`gestion_vehicule_categorie`)

**Auteur :** Achref Reguiai  
**Branche :** `gestion_vehicule_categorie`  
**Port :** `8087` · **ID Eureka :** `VEHICULE-SERVICE`  
**Stack :** Java 21 · Spring Boot `3.2.5` · Spring Cloud `2023.0.1` · Spring Data JPA (H2 `vehiculedb`) · Keycloak OAuth2 Resource Server (JWT) · Spring AMQP (RabbitMQ) · Actuator · SpringDoc OpenAPI `2.5.0` · Thymeleaf

---

## 📌 Vue d'ensemble de la branche

Cette branche contient l'implémentation complète du microservice **Véhicules & Catégories** (`Backend/vehicule-service`) :

- CRUD complet REST (`/api/vehicules`, `/api/categories`) avec DTOs immuables (`record`) et gestion des erreurs RFC 7807 `ProblemDetail`.
- Sécurité **Keycloak OAuth2 Resource Server (`SecurityConfig.java`)** : lecture publique du catalogue (`GET /api/vehicules/**`, `GET /api/categories/**`, `/uploads/**`, `/actuator/**`, `/swagger-ui.html`), écritures (`POST`/`PUT`/`PATCH`/`DELETE`) et Backoffice réservés au rôle `ADMIN`.
- Découverte dynamique **Netflix Eureka** (`VEHICULE-SERVICE`) + remontée de santé via **Spring Boot Actuator** (`/actuator/health`, `/actuator/info`, `/actuator/metrics`, `/actuator/loggers`) et **`VehiculeFleetHealthIndicator`**.
- Communication asynchrone **RabbitMQ (`RabbitMQConfig`, `VehiculeProducer`, `VehiculeConsumer`)** sur les files `vehicule.queue`, `vehicule.immobilise` et `location.terminee`.
- **Backoffice Thymeleaf Dark UI** (`/backoffice`) avec upload d'images (`FileStorageService`), carrousel et pagination.

*(L'intégration finale Java 17, Docker multi-conteneurs, API Gateway, tarifs journaliers, Frontend Angular et Recommandation IA Top 3 est consolidée sur `main`.)*

---

## 🎯 Fonctionnalités Métier Implémentées

| # | Fonctionnalité | Endpoint / Composant | Description |
|---|---|---|---|
| **1** | **Unicité Immatriculation** | `POST / PUT /api/vehicules` | Rejet des plaques en doublon (**HTTP `409 Conflict`**). |
| **2** | **Unicité Catégorie** | `POST / PUT /api/categories` | Rejet des noms de catégories existants insensibles à la casse (**HTTP `409`**). |
| **3** | **Protection suppression Catégorie** | `DELETE /api/categories/{id}` | Bloque la suppression si la catégorie contient encore des véhicules. |
| **4** | **Découverte disponibles** | `GET /api/vehicules/disponibles` | Retourne uniquement les véhicules au statut `DISPONIBLE`. |
| **5** | **Filtres & Recherche** | `/search`, `/statut/{statut}`, `/categorie/{id}` | Recherche par marque, statut ou catégorie. |
| **6** | **Recherche par Immatriculation** | `GET /api/vehicules/immatriculation/{plate}` | Consultation directe par numéro de plaque. |
| **7** | **Transitions Inter-Services** | `PATCH /api/vehicules/{id}/statut`, `/kilometrage` | Mise à jour de l'état (`DISPONIBLE`, `LOUE`, `EN_MAINTENANCE`) et du kilométrage. |
| **8** | **Statistiques Flotte** | `/stats/count-by-statut`, `/stats/count-by-categorie/{id}` | Comptage agrégé par statut et catégorie. |
| **9** | **Upload & Stockage Images** | `FileStorageService` + Backoffice UI | Stockage multipart dans `/uploads/` et affichage carrousel. |
| **10** | **Pagination & Tri** | `GET /api/vehicules/page`, `/api/categories/page` | Pagination Spring Data `Pageable` côté serveur. |
| **11** | **Messaging RabbitMQ** | `VehiculeProducer` / `VehiculeConsumer` | Émission sur `vehicule.queue` + écoute `vehicule.immobilise` & `location.terminee`. |
| **12** | **HealthIndicator Custom** | `VehiculeFleetHealthIndicator` | Métriques flotte + état du répertoire `/uploads/` exposés sur `/actuator/health`. |

---

## 🚀 Lancement & Tests

### Démarrer le microservice
```powershell
cd Backend\vehicule-service
.\mvnw.cmd spring-boot:run
```

### Tester une 2e instance (Load Balancing)
```powershell
cd Backend\vehicule-service
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.arguments=--server.port=8097"
```

### Exécuter les tests unitaires & d'intégration
```powershell
cd Backend\vehicule-service
.\mvnw.cmd test
```

### URLs de vérification
- **Backoffice Thymeleaf (ADMIN JWT / Keycloak activable) :** `http://localhost:8087/backoffice`
- **Swagger UI :** `http://localhost:8087/swagger-ui.html`
- **OpenAPI JSON :** `http://localhost:8087/v3/api-docs`
- **Actuator Health / Info / Loggers :** `http://localhost:8087/actuator/health` · `/actuator/info` · `/actuator/loggers`
- **H2 Console :** `http://localhost:8087/h2-console` (`jdbc:h2:mem:vehiculedb`, user `sa`)
