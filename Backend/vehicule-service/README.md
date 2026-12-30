# DriveAway — `vehicule-service` (Véhicules & Catégories)

**Auteur :** Achref Reguiai  
**Branche dédiée :** `gestion_vehicule_categorie` (intégrée dans `main`)  
**Port :** `8087` · **ID Eureka :** `VEHICULE-SERVICE`  
**Stack :** Java 17 · Spring Boot `3.2.5` · Spring Cloud `2023.0.1` · Spring Data JPA (H2 `vehiculedb`) · Keycloak OAuth2 Resource Server (JWT) · Spring AMQP (RabbitMQ) · Actuator · SpringDoc OpenAPI `2.5.0` · Thymeleaf · Angular 21 (`Frontend/DriveAway`)

---

## 1. Périmètre & Responsabilités

`vehicule-service` gère le cycle de vie complet du **catalogue de véhicules** et des **catégories** de la plateforme DriveAway :

- **Backend REST (`/api/vehicules`, `/api/categories`)** exposé derrière `api-gateway` (`lb://VEHICULE-SERVICE`, stratégie LoadBalancer **Random**) avec fallback Circuit Breaker `vehiculeCB`.
- **Sécurité Keycloak JWT (`SecurityConfig.java`)** : lecture publique du catalogue (`GET /api/vehicules/**`, `GET /api/categories/**`, `/uploads/**`, `/actuator/**`, `/v3/api-docs/**`), écritures (`POST`, `PUT`, `PATCH`, `DELETE`) et routes Backoffice réservées au rôle `ADMIN`.
- **Interface Utilisateur Angular intégrée :**
  - **Front-Office (`/vehicules`)** : recherche instantanée, filtres multi-critères (catégorie, statut, marque, année min/max, kilométrage max, tarif max), tri multicritères, galerie photos, et recommandation **Top 3 IA (Gemini)** basée sur les choix/réservations du client connecté (`hidden` pour les invités).
  - **Backoffice Admin (`/backoffice?tab=vehicules`)** : CRUD complet Véhicules & Catégories, upload/suppression d'images, recherche/tri, bascule rapide `ADMIN` **Front-office ↔ Backoffice**.
- **Consommation inter-services :** utilisé en **synchrone (OpenFeign)** par `reservation-service`, `facturation-service`, `agence-service` et `maintenance-service`, et connecté en **asynchrone (RabbitMQ)** aux événements flotte/maintenance/réservation.

---

## 2. Fonctionnalités Métier & Techniques Implémentées

| # | Fonctionnalité | Implémentation | Détails / Règles |
|---|---|---|---|
| **1** | **CRUD Véhicules & Catégories** | `VehiculeController`, `CategorieController` | DTOs immuables (`VehiculeRequest/Response`, `CategorieRequest/Response`), tarifs journaliers (`prixJournalier`), HTTP `201/200/204`. |
| **2** | **Unicité Immatriculation & Catégorie** | `VehiculeService`, `CategorieService` | Rejet des doublons avec `ConflictException` (**HTTP `409 Conflict`**). |
| **3** | **Protection suppression Catégorie** | `CategorieService.delete` | Bloque la suppression si la catégorie contient encore des véhicules (**HTTP `409`**). |
| **4** | **Recherche, Filtrage & Pagination** | `/api/vehicules`, `/page`, `/search`, `/disponibles`, `/statut/{s}`, `/categorie/{id}` | Filtrage combiné (`q`, `idCategorie`, `statut`, `marque`, `anneeMin`, `anneeMax`, `kmMax`, `prixMax`, `sortBy`, `direction`) + pagination `Pageable`. |
| **5** | **Transitions inter-services** | `PATCH /api/vehicules/{id}/statut`, `/kilometrage`, `/localisation` | Mise à jour directe d'état (`DISPONIBLE`, `LOUE`, `EN_MAINTENANCE`), contrôle odomètre strict et rattachement / relocalisation `idAgence` & `idPointRetrait`. |
| **6** | **Gestion des erreurs RFC 7807** | `GlobalExceptionHandler` | Retourne des `ProblemDetail` normalisés (`400`, `404`, `409`). |
| **7** | **Upload & Stockage Médias** | `FileStorageService`, `WebMvcConfig` | Upload multipart (`/api/vehicules/{id}/images`, `/api/categories/{id}/image`) servi sous `/uploads/**` (volume persisté en Docker). |
| **8** | **Actuator & HealthIndicator Custom** | `VehiculeFleetHealthIndicator` | Publie `/actuator/health` (`vehiculeFleet`), `/actuator/info`, `/actuator/metrics`, `/actuator/loggers` et remonte l'état dans Eureka. |
| **9** | **RabbitMQ Producer & Consumer** | `RabbitMQConfig`, `VehiculeProducer`, `VehiculeConsumer` | Publie sur `vehicule.queue` à la création et écoute `vehicule.queue`, `vehicule.immobilise`, `location.terminee`. |
| **10** | **OpenAPI / Swagger Bearer** | `OpenApiConfig` | Documentation complète avec schéma `bearerAuth` (JWT) accessible directement et via Gateway (`http://localhost:8080/swagger-ui.html`). |

---

## 3. Lancement & Tests du Microservice

### Exécution via Docker (dans la stack complète)
```powershell
docker compose up -d --build vehicule-service
```

### Exécution locale autonome (JDK 17)
```powershell
cd Backend\vehicule-service
.\mvnw.cmd spring-boot:run
```

Tester la répartition de charge **Random** en démarrant une 2e instance sur le port `8097` :
```powershell
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.arguments=--server.port=8097"
```

### Suite de tests JUnit / MockMvc
```powershell
cd Backend\vehicule-service
.\mvnw.cmd test
```
Couvre la création, les conflits `409` (plaque et catégorie), la protection de suppression, le filtrage multi-critères, les mises à jour de statut/kilométrage et l'intégration Actuator/Contexte Spring.

---

## 4. Points d'Accès

| Ressource | Via API Gateway | Accès direct |
|---|---|---|
| **API Catalogue Véhicules (Public GET)** | `http://localhost:8080/api/vehicules` | `http://localhost:8087/api/vehicules` |
| **API Catégories (Public GET)** | `http://localhost:8080/api/categories` | `http://localhost:8087/api/categories` |
| **Swagger UI & OpenAPI** | `http://localhost:8080/swagger-ui.html` | `http://localhost:8087/swagger-ui.html` |
| **Actuator Health / Info / Loggers** | `http://localhost:8080/vehicule-service/actuator/health` | `http://localhost:8087/actuator/health` |
| **Console H2** | — | `http://localhost:8087/h2-console` (`jdbc:h2:mem:vehiculedb`, user `sa`, `web-allow-others=true`) |
