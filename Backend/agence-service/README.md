# DriveAway — Microservice `agence-service`

**Responsable** : Mahmoud Arfaoui  
**Port** : `8085`  
**Service ID (Eureka)** : `AGENCE-SERVICE`  
**Route API Gateway (centrale)** : `/api/agences/**` → `lb://AGENCE-SERVICE`  
**Base de données dédiée** : H2 (`jdbc:h2:mem:agencedb;DB_CLOSE_DELAY=-1`, surchargeable via `SPRING_DATASOURCE_URL` pour MySQL/Docker)  
**Module** : Architecture Web Distribuée (AWD) — ESPRIT 2026–2027

---

## Stack technique
* Java 17 · Spring Boot `3.2.5` · Spring Cloud `2023.0.1`
* Spring Data JPA · H2 (Database-per-Service) · Bean Validation
* OpenAPI 3 / Swagger UI (`springdoc-openapi` `2.5.0`, compatible Swagger Unifié API Gateway + schéma sécurité **Bearer JWT**)
* Erreurs normalisées RFC 9457 (`application/problem+json`) incluant traduction OpenFeign (`502 Bad Gateway` / `503 Service Unavailable`)
* Spring Boot Actuator (`health`, `info`, `metrics`, `loggers`, **`prometheus`** + `AgenceNetworkHealthIndicator` ; `/actuator/env` fermé `404`)
* Sécurité Keycloak OAuth2 Resource Server (`SecurityConfig` RBAC `ADMIN`/`CLIENT`, `KEYCLOAK_JWK_SET_URI`, pilotable via `SECURITY_ENABLED`)
* Netflix Eureka Discovery Client (`spring.cloud.inetutils` filtre VMware/vEthernet et privilégie Tailscale `100.*`)
* OpenFeign + Resilience4j (`VehiculeClient` vers `vehicule-service`, `logger-level: basic`) & RabbitMQ (`agence.queue` + `notification.user` vers `notification-service` MongoDB)
* Valeur ajoutée : Monitoring **Prometheus + Grafana** (`docker compose --profile monitoring up -d`), **CI/CD GitHub Actions** (`.github/workflows/ci-agence-service.yml`) et suivi GPS temps réel **OSRM**

---

## Contrat d'API REST (`/api/agences`)

### Agences
| Méthode | URI | Rôle | Codes |
|---|---|---|---|
| `GET` | `/api/agences` | Lister, filtrer (`ville`, `nom`, `statut`, `ouvert24h`, `ouverteMaintenant`, `typePoint`, `retraitAutorise`, `retourAutorise`, `autreVilleAutorise`) et trier (`sortBy`, `direction`) | `200`, `400` |
| `GET` | `/api/agences/page` | Lister avec pagination (`page`, `size`) et filtres | `200`, `400` |
| `GET` | `/api/agences/{id}` | Détail d'une agence avec ses points de retrait (consommé par `reservation-service`) | `200`, `400`, `404` |
| `POST` | `/api/agences` | Créer une agence (+ en-tête `Location` + événement RabbitMQ `agence.queue`) | `201`, `400`, `409` |
| `PUT` | `/api/agences/{id}` | Remplacer complètement une agence | `200`, `400`, `404`, `409` |
| `DELETE` | `/api/agences/{id}` | Supprimer une agence (refusée `409` si elle possède encore des points) | `204`, `404`, `409` |
| `PATCH` | `/api/agences/{id}/horaires` | Modifier partiellement les horaires / jours / mode 24h | `200`, `400`, `404` |
| `PATCH` | `/api/agences/{id}/statut` | Changer le statut (`ACTIVE`, `FERMEE_TEMPORAIREMENT`, `FERMEE_DEFINITIVEMENT`) | `200`, `400`, `404` |
| `GET` | `/api/agences/{id}/ouverture` | Vérifier si l'agence est ouverte maintenant ou à `dateHeure` (ISO 8601) | `200`, `400`, `404` |
| `GET` | `/api/agences/{id}/retour-autorise` | Vérifier l'autorisation de retour (`?autreVille=true/false`) | `200`, `404` |
| `GET` | `/api/agences/proximite` | Trouver les agences dans un rayon GPS (`latitude`, `longitude`, `rayonKm`) | `200`, `400` |
| `GET` | `/api/agences/statistiques` | Statistiques agrégées du réseau | `200` |
| `GET` | `/api/agences/carte` | Mapping géographique unifié (agences, points de retrait et véhicules) | `200` |
| `GET` | `/api/agences/carte/tracking` | Flux temps réel GPS des véhicules (vitesse, cap, trajet, trace) | `200` |
| `PATCH` | `/api/agences/carte/tracking` | Configurer le suivi GPS temps réel (`?running=true/false&speedMultiplier=1\|2\|5&demoWhenOffline=true/false`) | `200` |
| `GET` | `/api/agences/{id}/vehicules-disponibles` | Consulter les véhicules disponibles depuis `vehicule-service` via OpenFeign + fallback Resilience4j | `200`, `404` |

### Points de retrait (sous-ressource)
| Méthode | URI | Rôle | Codes |
|---|---|---|---|
| `GET` | `/api/agences/points` | Lister et filtrer tous les points du réseau | `200` |
| `GET` | `/api/agences/{agenceId}/points` | Lister les points d'une agence | `200`, `404` |
| `GET` | `/api/agences/{agenceId}/points/{pointId}` | Consulter un point précis | `200`, `404` |
| `POST` | `/api/agences/{agenceId}/points` | Ajouter un point de retrait (+ en-tête `Location`) | `201`, `400`, `404`, `409` |
| `PUT` | `/api/agences/{agenceId}/points/{pointId}` | Remplacer un point de retrait | `200`, `400`, `404`, `409` |
| `PATCH` | `/api/agences/{agenceId}/points/{pointId}/parametres` | Basculer `retraitAutorise`, `retourAutorise`, `autreVilleAutorise`, `actif`, `capaciteMax` | `200`, `400`, `404`, `409` |
| `DELETE` | `/api/agences/{agenceId}/points/{pointId}` | Supprimer un point de retrait | `204`, `404` |

---

## Démarrage & Connexion à l'architecture centrale de l'équipe

> **Règle d'équipe :** Ne pas lancer un 2ᵉ Eureka (`:8761`) ni une 2ᵉ API Gateway (`:8080`) lorsque le serveur central d'Achref (`100.78.116.80`) est actif sur Tailscale.

### 1. Lancement standard (Eureka central sur Tailscale `100.78.116.80:8761`)
```powershell
cd Backend\agence-service
.\mvnw.cmd spring-boot:run
```

### 2. Surcharges optionnelles (RabbitMQ / Eureka / Docker)
```powershell
# Exemple avec RabbitMQ central d'Achref (100.78.116.80) ou Docker :
$env:EUREKA_SERVER_URL = "http://100.78.116.80:8761/eureka/"
$env:SPRING_RABBITMQ_HOST = "100.78.116.80"
.\mvnw.cmd spring-boot:run
```

### 3. Tests automatisés
```powershell
cd Backend\agence-service
.\mvnw.cmd clean test
```

### 4. Liens de vérification
* **Interface utilisateur (Front-Office & Admin)** : Angular Astra (`Frontend/DriveAway`) — `/agences` et `/backoffice?tab=agences`
* **Eureka central** : `http://100.78.116.80:8761`
* **API via Gateway centrale** : `http://100.78.116.80:8080/api/agences`
* **Swagger Unifié (Gateway)** : `http://100.78.116.80:8080/swagger-ui.html` (spécification : `/agence-service/v3/api-docs`)
* **Swagger UI local** : `http://localhost:8085/swagger-ui.html` (`http://localhost:8085/v3/api-docs`)
* **Actuator Health / Info / Prometheus** : `http://localhost:8085/actuator/health` · `/actuator/info` · `/actuator/prometheus`
* **Monitoring Prometheus & Grafana (profil Docker optionnel)** : `docker compose --profile monitoring up -d` → Prometheus `http://localhost:9090` · Grafana `http://localhost:3000` (`admin` / `admin`)
* **Sécurité Keycloak en local sans Keycloak** : passer `$env:SECURITY_ENABLED = "false"` avant `.\mvnw.cmd spring-boot:run`
* **Console H2** : `http://localhost:8085/h2-console`
  * **JDBC URL** : `jdbc:h2:mem:agencedb`
  * **User Name** : `sa`
  * **Password** : *(laisser vide)*
