# Audit Complet Ateliers, État du Projet, Architecture & Guide de Tests (Solo → Malek → Équipe)

> **Dernière vérification complète** : 2026-12-07  
> **Branche active** : `api-gateway` (`DriveAway`)  
> **Votre périmètre strict** : `eureka-server` (`:8761`), `api-gateway` (`:8080`), `vehicule-service` (`:8087`)

---

## 1. Matrice Complète de Conformité aux Ateliers

| Atelier du Cours | Exigences du PDF / DOCX | Statut sur Vos Modules | Implémentation & Valeur Ajoutée |
| :--- | :--- | :---: | :--- |
| **Atelier 1 : Eureka Server** | `@EnableEurekaServer`, `:8761`, `register-with-eureka=false`, `fetch-registry=false`, clients avec `@EnableDiscoveryClient`, test multi-instances | ✅ **100%+** | Filtrage `spring.cloud.inetutils` (ignore VMware/vEthernet), éviction rapide 5s en lab, `instance-id` par port pour multi-instances (`8087` & `8097`). *(Note : l'atelier générique utilise Node/Python en exemple ; DriveAway utilise 6 microservices Java Spring Boot).* |
| **Atelier 2 : Observabilité Actuator** | `health, info, metrics`, `show-details=always`, `eureka.client.healthcheck.enabled=true`, `info.app.*`, **`/actuator/loggers`**, **`HealthIndicator` personnalisé** | ✅ **100%+** | 1. **`VehiculeFleetHealthIndicator`** (`@Component("vehiculeFleet")`) expose les compteurs du parc et l'état du stockage `uploads` sous `/actuator/health`.<br>2. **`/actuator/loggers`** exposé dans `vehicule-service` pour changer le niveau de log à chaud.<br>3. Gateway expose `health,info,metrics,gateway` + **Dashboard Visuel Temps Réel (`:8080/`)**. |
| **Atelier 6 : API Gateway** | `@EnableDiscoveryClient`, routes dynamiques `lb://`, logs `DEBUG` (`gateway`, `netty`, `loadbalancer`), **stratégie LoadBalancer non-défaut (`RandomLoadBalancer`)**, **Portail Swagger Unifié**, **Collection Postman JSON**, **Bonus Circuit Breaker** | ✅ **100%+** | 1. **`RandomLoadBalancer`** isolé sur `VEHICULE-SERVICE` (`VehiculeLoadBalancerConfig` sans `@Configuration`, `cache.ttl=10s`) avec logs `⚖️ [LOAD-BALANCER: RANDOM]`.<br>2. **`DedupeResponseHeader`** anti-doublon CORS sur les 8 routes.<br>3. **`FallbackController`** + Resilience4j `CircuitBreaker` (`/fallback/vehicules`, timeout `5s`).<br>4. **Swagger Unifié** (`http://localhost:8080/swagger-ui.html`) + [DriveAway_API_Gateway.postman_collection.json](file:///c:/Users/achre/Downloads/projet%20web%20distrubué/DriveAway/Documentation/DriveAway_API_Gateway.postman_collection.json). |
| **Atelier 3 : OpenFeign (Synchrone)** | Fournisseur exposant DTOs propres (pas d'entités JPA) + endpoints inter-services | ✅ **100%** | `vehicule-service` expose `VehiculeResponse` / `CategorieResponse` (`record` DTOs), `ProblemDetail` (`404`, `409`), `PATCH /{id}/statut`, `PATCH /{id}/kilometrage`. |
| **Atelier RabbitMQ (Asynchrone)** | Erlang + RabbitMQ (`:15672`), `spring-boot-starter-amqp`, `RabbitMQConfig` queue durable, Producer + `@RabbitListener` Consumer | ✅ **100%+** | `vehicule-service` déclare `vehicule.queue`, `vehicule.immobilise` *(Farah)* et `location.terminee`, publie via `VehiculeProducer` lors d'un ajout, consomme via `VehiculeConsumer`, et garde `management.health.rabbit.enabled=false`. |

---

## 2. Schéma d'Architecture Actuelle & Flux Complétés

```mermaid
flowchart TB
    subgraph Clients["Clients & Navigateur (Port Unique :8080)"]
        Browser["Navigateur / Backoffice UI / Swagger Unifié / Postman / Angular"]
    end

    subgraph Achref["Infrastructure & Parc — Achref (100.78.116.80)"]
        GW["API GATEWAY (:8080)\nWebFlux / Netty (Asynchrone non-bloquant)\n- @EnableDiscoveryClient\n- Global CORS + DedupeResponseHeader\n- RandomLoadBalancer (lb://VEHICULE-SERVICE)\n- RoundRobinLoadBalancer (autres services)\n- Resilience4j CircuitBreaker (/fallback/vehicules)\n- LoggingGlobalFilter (host:port) + Dashboard /\n- Unified Swagger (/swagger-ui.html)"]
        EUR["EUREKA SERVER (:8761)\nNetflix Eureka Registry\n- Eviction 5s | inetutils Tailscale\n- Healthcheck Actuator bridge"]
        VEH1["VEHICULE-SERVICE #1 (:8087)\nH2 (vehiculedb) + Thymeleaf /backoffice\nActuator (health,info,metrics,loggers)\nVehiculeFleetHealthIndicator\nRabbitMQ Producer & Consumer"]
        VEH2["VEHICULE-SERVICE #2 (:8097)\n(Instance optionnelle test LoadBalancer)"]
        RMQ["RabbitMQ + Erlang Broker\nAMQP :5672 | Web UI :15672\nQueues: vehicule.queue, vehicule.immobilise,\nlocation.terminee, paiementQueue"]
    end

    subgraph Equipe["Microservices de l'Équipe (Réseau Tailscale)"]
        MAL["FACTURATION-SERVICE (:8083)\nMalek | 100.92.208.91 | MySQL\n+ RabbitMQ PaiementProducer"]
        WIS["UTILISATEUR-SERVICE (:8081)\nWissal | 100.105.212.117 | H2"]
        NOU["RESERVATION-SERVICE (:8082)\nNouha | 100.94.170.81 | MySQL"]
        MAH["AGENCE-SERVICE (:8085)\nMahmoud | H2 | Swagger + Actuator"]
        FAR["MAINTENANCE-SERVICE (:8086)\nFarah | 100.103.248.32 | H2\n+ FeignClient + RabbitMQ"]
    end

    Browser -->|HTTP Synchrone| GW
    GW <-->|Fetch Registry| EUR
    VEH1 -.->|Register + Heartbeat + /health| EUR
    VEH2 -.->|Register + Heartbeat| EUR
    MAL -.->|Register + Heartbeat| EUR
    WIS -.->|Register + Heartbeat| EUR
    NOU -.->|Register + Heartbeat| EUR
    MAH -.->|Register + Heartbeat| EUR
    FAR -.->|Register + Heartbeat| EUR

    GW ===>|RandomLoadBalancer| VEH1
    GW ===>|RandomLoadBalancer| VEH2
    GW ===>|RoundRobin lb://| MAL
    GW ===>|RoundRobin lb://| WIS
    GW ===>|RoundRobin lb://| NOU
    GW ===>|RoundRobin lb://| MAH
    GW ===>|RoundRobin lb://| FAR

    VEH1 <-->|AMQP Async| RMQ
    MAL -.->|AMQP Async| RMQ
    FAR -.->|AMQP Async| RMQ
    FAR -.->|OpenFeign HTTP Sync| VEH1
```

---

## 3. État GitHub vs. Local (Équipe DriveAway au 2026-12-07)

| Module / Branche | Statut | Ce qu'il faut retenir pour les tests |
| :--- | :---: | :--- |
| **`eureka-server`**, **`api-gateway`**, **`vehicule-service`** *(Votre branche locale `api-gateway`)* | ✅ **Prêts** | Tous les tests Maven passent (`Tests run: 1, Failures: 0, Errors: 0`, `BUILD SUCCESS`). Pensez à `git commit` + `git push` vos nouveaux ajouts sur `api-gateway` quand vous aurez fini vos tests locaux. |
| **`origin/facturation`** *(Malek — `bbf00e4`)* | ✅ **Prêt pour test** | Port `8083`, IP `100.92.208.91`, Eureka `100.78.116.80:8761`, MySQL (`127.0.0.1:3306/driveaway`), RabbitMQ (`paiementQueue` + `paiement-consumer-test`). Pas encore de Swagger `2.5.0`. |
| **`origin/user`** *(Wissal — `d947294`)* | ✅ **Corrigé** | `3.2.5` + `2023.0.1`, `utilisateur-service:8081`, `@EnableDiscoveryClient`, Actuator, Eureka `100.78.116.80:8761`, IP `100.105.212.117`. |
| **`origin/reservation-service`** *(Nouha — `acbdb35`)* | ✅ **Corrigé** | Port `8082`, Eureka `100.78.116.80:8761`, IP `100.94.170.81`, MySQL (`localhost:3307/reservation_db`). |
| **`origin/agence-service`** *(Mahmoud — `60fa683`)* | ✅ **Prêt** | Port `8085`, `3.2.5` + `2023.0.1`, Swagger + Actuator. Passer `EUREKA_SERVER_URL=http://100.78.116.80:8761/eureka/` sur Tailscale. |
| **`origin/maintenance`** *(Farah — `32d6599`)* | ⚠️ **2 points à corriger chez elle** | Eureka `8761` + OpenFeign + RabbitMQ + Swagger OK, **MAIS** : (1) elle a poussé un `Backend/api-gateway` sur port `8085` (conflit avec Mahmoud, ne pas garder au merge final), (2) son `VehiculeDTO` attend `id` alors que votre JSON renvoie `idVehicule`. |

---

## 4. Phase 1 — Comment Tester 100% en Local (En Solo)

### Étape 1.1 — Ordre de Démarrage
1. **RabbitMQ** : Vérifiez que le service Windows RabbitMQ tourne (`http://localhost:15672/#/`, login `guest` / `guest`).
2. **`EurekaServerApplication`** (`Backend/eureka-server`, port `8761`).
3. **`VehiculeServiceApplication`** (`Backend/vehicule-service`, port `8087`) → déclare automatiquement `vehicule.queue`, `vehicule.immobilise`, `location.terminee` dans RabbitMQ.
4. **`ApiGatewayApplication`** (`Backend/api-gateway`, port `8080`).

### Étape 1.2 — Checklist de Validation Locale (1 Instance)
1. **Eureka (`http://localhost:8761`)** : `API-GATEWAY` et `VEHICULE-SERVICE` sont **`UP (1)`**.
2. **Actuator & Custom HealthIndicator (`http://localhost:8087/actuator/health`)** : Vérifiez la présence du bloc personnalisé **`vehiculeFleet`** (`status: UP`, `totalVehicules`, `vehiculesDisponibles`, `totalCategories`, `uploadsStorageReady`).
3. **Actuator Info & Metrics (`http://localhost:8087/actuator/info` et `/actuator/metrics/http.server.requests`)** : Vérifiez les métadonnées et le compteur HTTP.
4. **Actuator Loggers à chaud (Atelier 2)** :
   - Ouvrez `http://localhost:8087/actuator/loggers/com.driveaway.vehicule`.
   - Dans Postman (ou PowerShell), modifiez le niveau sans redémarrer :
     ```powershell
     Invoke-RestMethod -Method Post -Uri "http://localhost:8087/actuator/loggers/com.driveaway.vehicule" -ContentType "application/json" -Body '{"configuredLevel":"DEBUG"}'
     ```
5. **Gateway Dashboard & Routes** :
   - `http://localhost:8080/` → Tableau Live montrant `Target: lb://<IP>:8087`.
   - `http://localhost:8080/actuator/gateway/routes` → 8 routes actives + filtre `DedupeResponseHeader` et `CircuitBreaker`.
6. **Backoffice & API via Gateway** :
   - `http://localhost:8080/backoffice` (UI HTML complète) et `http://localhost:8080/api/vehicules` (JSON).
7. **Portail Swagger Unifié & Postman (Atelier 6 Partie 4)** :
   - `http://localhost:8080/swagger-ui.html` → sélectionnez `vehicule-service (Achref)` en haut à droite.
   - Importez [DriveAway_API_Gateway.postman_collection.json](file:///c:/Users/achre/Downloads/projet%20web%20distrubué/DriveAway/Documentation/DriveAway_API_Gateway.postman_collection.json) dans Postman et exécutez le dossier **1. Vehicule Service** et **4. Observabilité**.

### Étape 1.3 — Test RabbitMQ en Solo
1. Ouvrez `http://localhost:15672/#/queues` → vérifiez les 3 queues (`vehicule.queue`, `vehicule.immobilise`, `location.terminee`), chacune avec **1 consumer**.
2. **Envoi automatique** : Ajoutez un véhicule via `http://localhost:8080/backoffice/vehicules/new` (ou Postman `POST http://localhost:8080/api/vehicules`) → la console IntelliJ de `vehicule-service` affiche :
   - `Notification envoyée à RabbitMQ [vehicule.queue] : Nouveau véhicule disponible : ...`
   - `NOUVELLE NOTIFICATION` (reçu par `VehiculeConsumer`).
3. **Test Asynchrone (Preuve file d'attente)** :
   - Arrêtez `vehicule-service`.
   - Dans `http://localhost:15672/#/queues` → cliquez **`vehicule.immobilise`** → **Publish message** → Payload `"Test panne véhicule #1"` → **Publish**.
   - Vérifiez **`Ready: 1`**.
   - Redémarrez `vehicule-service` → le message s'affiche immédiatement en console et `Ready` repasse à `0`.

### Étape 1.4 — Test 2 Instances + `RandomLoadBalancer`
1. Laissez tourner `eureka-server` (`8761`), `api-gateway` (`8080`) et `vehicule-service` #1 (`8087`).
2. Lancez une **2ᵉ instance** de `vehicule-service` sur le port **`8097`** :
   ```powershell
   cd "c:\Users\achre\Downloads\projet web distrubué\DriveAway\Backend\vehicule-service"
   ..\eureka-server\mvnw.cmd spring-boot:run -Dspring-boot.run.arguments="--server.port=8097"
   ```
   *(Ou dans IntelliJ : Run Config → Allow multiple instances → Duplicate avec `--server.port=8097`).*
3. Attendez ~15–30s que `http://localhost:8761` affiche **`VEHICULE-SERVICE` — `UP (2)`** (`:8087` et `:8097`).
4. Attendez 10s (`cache.ttl: 10s`), puis appelez `http://localhost:8080/api/vehicules` 8 à 10 fois.
5. Vérifiez :
   - Console `api-gateway` : `⚖️ [LOAD-BALANCER: RANDOM] Service=VEHICULE-SERVICE -> Selected=<IP>:8087` / `:8097` (ordre aléatoire).
   - Dashboard `http://localhost:8080/` : la colonne **Target** alterne aléatoirement entre `:8087` et `:8097`.

### Étape 1.5 — Test Bonus Circuit Breaker (Resilience4j)
1. Coupez toutes les instances de `vehicule-service` (`8087` et `8097`).
2. Ouvrez `http://localhost:8080/api/vehicules`.
3. Résultat attendu : la Gateway renvoie proprement :
   ```json
   {
     "service": "VEHICULE-SERVICE",
     "message": "Service Véhicules temporairement indisponible (Circuit Breaker actif)",
     "degraded": true,
     "timestamp": "..."
   }
   ```

---

## 5. Phase 2 — Comment Tester Avec Malek From Scratch (`facturation-service`)

### A. Sur Votre PC (`100.78.116.80`)
1. Vérifiez Tailscale connecté (`100.78.116.80`) et `tailscale status` voyant Malek (`100.92.208.91`).
2. Ouvrez les ports TCP Windows Firewall : **`8761`**, **`8080`**, **`8087`** *(et **`5672`** si vous partagez votre RabbitMQ)*.
3. Démarrez dans l'ordre : `eureka-server` (`:8761`) → `vehicule-service` (`:8087`) → `api-gateway` (`:8080`).

### B. Sur le PC de Malek (`100.92.208.91`)
1. `git checkout facturation` + `git pull`.
2. Tailscale allumé (`100.92.208.91`) + `ping 100.78.116.80` OK.
3. Démarrer **MySQL (XAMPP)** (`127.0.0.1:3306`, base `driveaway`).
4. **RabbitMQ** :
   - *Recommandé* : Malek lance son propre RabbitMQ local + `paiement-consumer-test` (`localhost:5672`).
   - *Si connexion vers votre RabbitMQ (`100.78.116.80:5672`)* : créez d'abord un utilisateur non-`guest` (ex. `driveaway` / `driveaway`) dans votre `http://localhost:15672/#/users` (car RabbitMQ bloque `guest` à distance !).
5. Lancer **UNIQUEMENT `facturation-service` (`:8083`)** *(NE PAS lancer son Eureka ni sa Gateway)* :
   ```powershell
   $env:EUREKA_SERVER_URL = "http://100.78.116.80:8761/eureka/"
   $env:EUREKA_INSTANCE_IP = "100.92.208.91"
   .\Lancer-Facturation.cmd
   ```

### C. Tests Croisés à Valider Ensemble
1. **Eureka** (`http://100.78.116.80:8761`) : **`API-GATEWAY` (`100.78.116.80:8080`)**, **`VEHICULE-SERVICE` (`100.78.116.80:8087`)**, et **`FACTURATION-SERVICE` (`100.92.208.91:8083`)** tous `UP`.
2. **Gateway → Facturation** : Depuis les 2 PCs, testez via Postman (`gatewayUrl = http://100.78.116.80:8080` ou `localhost:8080`) :
   - `GET .../api/factures`
   - `GET .../api/paiements/disponibilite`
   - `GET .../api/cautions`
   - `POST .../api/factures` puis `POST .../api/factures/1/paiements/especes` (déclenche la notif `paiementQueue` de Malek !).
3. **Monitoring Live chez Achref (`http://localhost:8080/`)** : Vérifiez l'IP **`100.92.208.91 (Malek)`** et la cible **`lb://100.92.208.91:8083`**.
4. **Gateway → Backoffice Achref depuis le PC de Malek** : Malek ouvre `http://100.78.116.80:8080/backoffice/vehicules/new` et crée un véhicule → visible chez Achref + notif RabbitMQ `vehicule.queue` !

---

## 6. Phase 3 — Ajouter Ensuite Les Autres Coéquipiers (Un par Un)

Une fois le duo **Achref + Malek** validé :
1. **Wissal (`origin/user`, `100.105.212.117:8081`)** : Démarre `utilisateur-service` (déjà configuré vers `100.78.116.80:8761` !) → testez `http://100.78.116.80:8080/api/users` et `/api/profils`.
2. **Nouha (`origin/reservation-service`, `100.94.170.81:8082`)** : Démarre MySQL (`3307`) + `reservation-service` → testez `http://100.78.116.80:8080/api/reservations`.
3. **Mahmoud (`origin/agence-service`, `:8085`)** : Démarre `agence-service` avec `EUREKA_SERVER_URL=http://100.78.116.80:8761/eureka/` → testez `http://100.78.116.80:8080/api/agences` + Swagger unifié (`agence-service (Mahmoud)`).
4. **Farah (`origin/maintenance`, `100.103.248.32:8086`)** : Démarre **UNIQUEMENT `maintenance-service`** *(pas son `api-gateway` port `8085` !)* → testez `http://100.78.116.80:8080/api/maintenance/interventions`, son OpenFeign vers `vehicule-service`, et sa file RabbitMQ `vehicule.immobilise` !
