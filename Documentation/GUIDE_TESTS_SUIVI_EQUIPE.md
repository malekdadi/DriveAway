# Guide de Test & Liens Officiels de l'Équipe pour le Suivi — DriveAway

> **À envoyer à toute l'équipe** une fois que chacun a exécuté les corrections de [`PROMPTS_IA_COEQUIPERS_DRIVEAWAY.md`](file:///C:/Users/achre/Downloads/projet%20web%20distrubué/DriveAway/Documentation/PROMPTS_IA_COEQUIPERS_DRIVEAWAY.md).  
> **Serveur central d'Achref (Tailscale) :** `100.78.116.80` (`eureka-server :8761`, `api-gateway :8080`, `vehicule-service :8087`).

---

## 1. Liens Centraux (Infrastructure Partagée)

| Service / Outil | Lien Réseau (Tailscale — depuis n'importe quel PC) | Lien Local (PC qui héberge) | Rôle pour le Suivi |
| :--- | :--- | :--- | :--- |
| **Eureka Dashboard** | `http://100.78.116.80:8761` | `http://localhost:8761` | Prouve que les 6 microservices sont découverts dynamiquement (`UP`, IP `100.x`, lien `/actuator/info`). |
| **Eureka Target URL** | `http://100.78.116.80:8761/eureka/` | `http://localhost:8761/eureka/` | Valeur de `EUREKA_SERVER_URL` à passer au démarrage de chaque service. |
| **API Gateway Control Center** | `http://100.78.116.80:8080/` | `http://localhost:8080/` | Dashboard temps réel montrant IP client, route, cible `host:port` et latence `ms`. |
| **Swagger Unifié (Toute l'équipe)** | `http://100.78.116.80:8080/swagger-ui.html` | `http://localhost:8080/swagger-ui.html` | 1 seule interface Swagger pour tester tous les services (sélecteur en haut à droite). |
| **Actuator Routes Gateway** | `http://100.78.116.80:8080/actuator/gateway/routes` | `http://localhost:8080/actuator/gateway/routes` | Montre toutes les routes dynamiques `lb://` et les filtres (`CircuitBreaker`, `DedupeResponseHeader`). |
| **RabbitMQ Management UI** | `http://<IP_PC_RABBITMQ>:15672/#/queues` | `http://localhost:15672/#/queues` | Interface Erlang/AMQP (`guest`/`guest` en local) pour voir queues, consumers et messages en direct. |

---

## 2. Règles Avant de Lancer les Tests (Éviter 99% des Bugs)

1. **Tailscale allumé** sur tous les PCs + test `ping 100.78.116.80` OK.
2. **UN SEUL Eureka et UNE SEULE API Gateway :** seul Achref lance `eureka-server` (`:8761`) et `api-gateway` (`:8080`). Aucun coéquipier ne doit lancer sa propre Gateway ou son propre Eureka.
3. **Conflit de port interdit :** Farah ne lance `notification-user` qu'après l'avoir passé sur le port **`8088`** (le port `8087` appartient à `vehicule-service` d'Achref).
4. **Bases MySQL démarrées avant le lancement** pour Malek (`facturation_db` / `driveaway` sur `3306`) et Nouha (`reservation_db` sur `3307`).
5. **RabbitMQ :** chaque service a `management.health.rabbit.enabled=false` pour rester `UP` dans Eureka même sans RabbitMQ, mais **pour tester l'asynchrone du suivi**, gardez un RabbitMQ actif. *(Si vous vous connectez à un RabbitMQ distant, créez un utilisateur non-`guest` dans `:15672/#/users`, car `guest` est bloqué à distance par défaut).*

---

## 3. Fiche Individuelle de Liens & Tests par Coéquipier

### A. Achref — `vehicule-service` (`:8087`) + `eureka-server` (`:8761`) + `api-gateway` (`:8080`)
- **Liens directs :**
  - Health + Custom `vehiculeFleet` : `http://100.78.116.80:8087/actuator/health`
  - Info / Metrics / Loggers : `http://100.78.116.80:8087/actuator/info` · `/actuator/metrics` · `/actuator/loggers/com.driveaway.vehicule`
  - Swagger direct / Gateway : `http://100.78.116.80:8080/vehicule-service/v3/api-docs`
- **Liens via API Gateway (`:8080`) :**
  - Backoffice UI : `http://100.78.116.80:8080/backoffice`
  - `GET http://100.78.116.80:8080/api/vehicules`
  - `GET http://100.78.116.80:8080/api/vehicules/disponibles`
  - `GET http://100.78.116.80:8080/api/categories`
- **Queues RabbitMQ :** déclare `vehicule.queue`, `vehicule.immobilise`, `location.terminee`.

---

### B. Malek — `facturation-service` (`:8083`) + `paiement-consumer-test`
- **Commande de lancement (sur le PC de Malek) :**
  ```powershell
  $env:EUREKA_SERVER_URL = "http://100.78.116.80:8761/eureka/"
  $env:EUREKA_INSTANCE_IP = "100.92.208.91"
  .\Lancer-Facturation.cmd
  ```
- **Liens locaux (PC de Malek) :**
  - Health / Info / Metrics : `http://localhost:8083/actuator/health` · `/actuator/info` · `/actuator/metrics`
  - Swagger direct : `http://localhost:8083/swagger-ui.html` · `http://localhost:8083/v3/api-docs`
  - Page test HTML directe : `http://localhost:8083/test-facturation.html`
- **Liens via API Gateway d'Achref (`:8080`) :**
  - Page test HTML via Gateway : `http://100.78.116.80:8080/facturation-service/test-facturation.html`
  - OpenAPI Spec (Swagger unifié) : `http://100.78.116.80:8080/facturation-service/v3/api-docs`
  - `GET http://100.78.116.80:8080/api/factures`
  - `GET http://100.78.116.80:8080/api/factures/stats`
  - `GET http://100.78.116.80:8080/api/factures/vehicules` *(OpenFeign vers `VEHICULE-SERVICE` + fallback `VehicleCatalogue`)*
  - `GET http://100.78.116.80:8080/api/cautions`
  - `GET http://100.78.116.80:8080/api/paiements/disponibilite`
- **Checks de validation Suivi :**
  1. Ouvrir `http://100.78.116.80:8080/facturation-service/test-facturation.html` -> plus bloqué sur `"Connexion à l'API..."`, UUID rempli, véhicules chargés.
  2. Créer une facture + enregistrer un paiement espèces -> vérifier le log RabbitMQ `paiementQueue` dans `paiement-consumer-test`.
  3. Couper `vehicule-service` chez Achref -> recharger `/api/factures/vehicules` -> doit renvoyer la liste fallback sans erreur `500` !

---

### C. Nouha — `reservation-service` (`:8082`)
- **Commande de lancement (sur le PC de Nouha) :**
  ```powershell
  cd Backend\reservation-service
  $env:EUREKA_SERVER_URL = "http://100.78.116.80:8761/eureka/"
  $env:INSTANCE_IP = "100.94.170.81"
  .\mvnw.cmd spring-boot:run
  ```
- **Liens locaux (PC de Nouha) :**
  - Health / Info / Metrics : `http://localhost:8082/actuator/health` · `/actuator/info` · `/actuator/metrics`
  - Swagger direct : `http://localhost:8082/swagger-ui.html` · `http://localhost:8082/v3/api-docs`
- **Liens via API Gateway d'Achref (`:8080`) :**
  - OpenAPI Spec (Swagger unifié) : `http://100.78.116.80:8080/reservation-service/v3/api-docs`
  - `GET http://100.78.116.80:8080/api/reservations`
  - `GET http://100.78.116.80:8080/api/reservations/conflits?vehiculeId=1` *(utilisé par Farah via OpenFeign)*
  - `GET http://100.78.116.80:8080/api/reservations/contrats`
  - `GET http://100.78.116.80:8080/api/reservations/contrats/en-retard`
- **Checks de validation Suivi :**
  1. `mvn test` passe à 100% (`ReservationFluxIntegrationTest` + `VehiculeClientFallbackFactoryTest`).
  2. `GET .../api/reservations/conflits?vehiculeId=1` répond en `200 OK` JSON (`enConflit`).
  3. `PATCH .../api/reservations/contrats/{id}/depart` puis `PATCH .../api/reservations/contrats/{id}/retour` -> publie `"<vehiculeId>:<kilometrageRetour>"` sur RabbitMQ `"location.terminee"` (visible dans `VehiculeConsumer` d'Achref et `LocationConsumer` de Farah).

---

### D. Farah — `maintenance-service` (`:8086`) + `notification-user` (`:8088` après fix)
- **Commande de lancement (sur le PC de Farah) :**
  ```powershell
  cd Backend\maintenance-service
  $env:EUREKA_SERVER_URL = "http://100.78.116.80:8761/eureka/"
  $env:INSTANCE_IP = "100.103.248.32"
  .\mvnw.cmd spring-boot:run
  ```
- **Liens locaux (PC de Farah) :**
  - Health / Info / Metrics : `http://localhost:8086/actuator/health` · `/actuator/info` · `/actuator/metrics`
  - Swagger direct : `http://localhost:8086/swagger-ui.html` · `http://localhost:8086/v3/api-docs`
  - H2 Console : `http://localhost:8086/h2-console`
  - `notification-user` (après passage sur `8088`) : `http://localhost:8088/actuator/health`
- **Liens via API Gateway d'Achref (`:8080`) :**
  - OpenAPI Spec (Swagger unifié) : `http://100.78.116.80:8080/maintenance-service/v3/api-docs`
  - `GET http://100.78.116.80:8080/api/maintenance/interventions`
  - `GET http://100.78.116.80:8080/api/maintenance/interventions/dashboard`
  - `GET http://100.78.116.80:8080/api/maintenance/interventions/tco/1`
  - `GET http://100.78.116.80:8080/api/maintenance/interventions/garages-proches`
  - `GET http://100.78.116.80:8080/api/maintenance/immobilisations`
- **Checks de validation Suivi :**
  1. `Backend/` ne contient plus `api-gateway/`, `eureka-server/`, etc., et `notification-user` est passé de `8087` -> `8088`.
  2. `POST http://100.78.116.80:8080/api/maintenance/immobilisations` avec `vehiculeId=1` -> `VehiculeClient` lit bien `idVehicule` depuis Achref (pas `null`), `ReservationClient` appelle `/api/reservations/conflits?vehiculeId=1` chez Nouha (ou fallback propre si Nouha est hors ligne), et envoie un message sur `"vehicule.immobilise"` (reçu par `VehiculeConsumer` d'Achref).
  3. Envoyer `"1:10200"` sur la queue RabbitMQ `"location.terminee"` -> `LocationConsumer` déclenche `VidangeService` et crée automatiquement une intervention `VIDANGE` + immobilisation (car `10200 % 10000 = 200 < 500`).

---

### E. Wissal — `utilisateur-service` (`:8081`)
- **Commande de lancement (sur le PC de Wissal) :**
  ```powershell
  cd Backend\utilisateur-service
  $env:EUREKA_SERVER_URL = "http://100.78.116.80:8761/eureka/"
  $env:INSTANCE_IP = "100.105.212.117"
  .\mvnw.cmd spring-boot:run
  ```
- **Liens locaux (PC de Wissal) :**
  - Health / Info / Metrics : `http://localhost:8081/actuator/health` · `/actuator/info` · `/actuator/metrics`
  - Swagger direct : `http://localhost:8081/swagger-ui.html` · `http://localhost:8081/v3/api-docs`
  - H2 Console : `http://localhost:8081/h2-console`
- **Liens via API Gateway d'Achref (`:8080`) :**
  - OpenAPI Spec (Swagger unifié) : `http://100.78.116.80:8080/utilisateur-service/v3/api-docs`
  - `GET http://100.78.116.80:8080/api/users`
  - `GET http://100.78.116.80:8080/api/users/1`
  - `GET http://100.78.116.80:8080/api/profils`
  - `GET http://100.78.116.80:8080/api/profils/1/permis-valide`
- **Checks de validation Suivi :**
  1. `/actuator/health` et `/actuator/info` renvoient du JSON (`UP` + `info.app`).
  2. `/v3/api-docs` répond `200 OK` et `utilisateur-service (Wissal)` apparaît dans le Swagger unifié d'Achref.
  3. Aucun header CORS en double (`@CrossOrigin("*")` retiré ou désactivé derrière Gateway).

---

### F. Mahmoud — `agence-service` (`:8085`)
- **Commande de lancement (sur le PC de Mahmoud) :**
  ```powershell
  cd Backend\agence-service
  $env:EUREKA_SERVER_URL = "http://100.78.116.80:8761/eureka/"
  .\mvnw.cmd spring-boot:run
  ```
- **Liens locaux (PC de Mahmoud) :**
  - Health / Info / Metrics : `http://localhost:8085/actuator/health` · `/actuator/info` · `/actuator/metrics`
  - Swagger direct : `http://localhost:8085/swagger-ui.html` · `http://localhost:8085/v3/api-docs`
  - H2 Console : `http://localhost:8085/h2-console`
- **Liens via API Gateway d'Achref (`:8080`) :**
  - OpenAPI Spec (Swagger unifié) : `http://100.78.116.80:8080/agence-service/v3/api-docs`
  - `GET http://100.78.116.80:8080/api/agences`
  - `GET http://100.78.116.80:8080/api/agences/page`
  - `GET http://100.78.116.80:8080/api/agences/1/ouverture`
  - `GET http://100.78.116.80:8080/api/agences/1/retour-autorise`
  - `GET http://100.78.116.80:8080/api/agences/proximite`
  - `GET http://100.78.116.80:8080/api/agences/statistiques`
  - `GET http://100.78.116.80:8080/api/agences/points`
- **Checks de validation Suivi :**
  1. `Backend/api-gateway` et `Backend/eureka-server` bien supprimés de sa branche GitHub.
  2. Enregistré dans Eureka (`100.78.116.80:8761`) avec son IP Tailscale `100.x` (pas VMware `192.168.56.x`).
  3. `mvn clean test` passe à 100% + visible dans `http://100.78.116.80:8080/swagger-ui.html`.

---

## 4. Test d'Intégration Global (Répétition Générale du Suivi à 6 PCs)

Une fois que les 6 microservices sont **`UP`** dans `http://100.78.116.80:8761`, déroulez ce **scénario bout-en-bout unique** :

1. **Swagger Unifié (`http://100.78.116.80:8080/swagger-ui.html`) :** vérifier que **chacun des 6 services** s'affiche dans le menu déroulant en haut à droite.
2. **Création Véhicule (Achref) :** `http://100.78.116.80:8080/backoffice` -> ajouter ou voir véhicule `id=1` -> RabbitMQ `vehicule.queue` loggé.
3. **Facturation OpenFeign Sync (Malek) :** ouvrir `http://100.78.116.80:8080/facturation-service/test-facturation.html` -> voir les véhicules d'Achref dans le menu -> créer facture + payer -> RabbitMQ `paiementQueue`.
4. **Réservation OpenFeign Sync + Retour RabbitMQ Async (Nouha -> Achref + Farah) :**
   - Créer une réservation (`POST .../api/reservations` avec `clientId=1`, `vehiculeId=1`, `agenceRetraitId=1`) -> vérifie véhicule/client/agence.
   - Faire `PATCH .../contrats/{id}/depart` puis `PATCH .../contrats/{id}/retour` avec `kilometrageRetour=10200` -> Nouha envoie `"1:10200"` sur `"location.terminee"` -> Achref reçoit la notif dans `VehiculeConsumer` ET Farah planifie une vidange automatique + immobilisation + notif `"vehicule.immobilise"`.
5. **Gateway Dashboard (`http://100.78.116.80:8080/`) :** montrer à la professeure que chaque appel de toute l'équipe est apparu en direct dans **Live Request Audit Stream** avec l'IP Tailscale du collègue et la cible `host:port` !
