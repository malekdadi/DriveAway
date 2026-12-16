# Guide Complet de Soutenance & Démonstration Live — DriveAway (ESPRIT AWD)

> **Objectif :** Ce guide est ton **plan de vol exact** pour présenter le projet devant la professeure du début à la fin : quoi démarrer, quels onglets/liens ouvrir, quoi montrer dans le code, quoi cliquer en direct, et comment expliquer chaque **Atelier** + tous les **Bonus** ajoutés au-dessus.

---

## 1. Préparation 2 Minutes Avant la Professeure (Checklist Démarrage)

### A. Ordre exact de lancement sur ton PC (Windows)

1. **Vérifier RabbitMQ (Broker Erlang/AMQP)** :
   - Vérifie que le service Windows **RabbitMQ** est démarré (`http://localhost:15672` accessible avec `guest` / `guest`).
2. **Démarrer Eureka Server (`:8761`)** :
   - IntelliJ : Run `EurekaServerApplication` (`Backend/eureka-server`)
   - Ou PowerShell :
     ```powershell
     cd "C:\Users\achre\Downloads\projet web distrubué\DriveAway\Backend\eureka-server"
     .\mvnw.cmd spring-boot:run
     ```
3. **Démarrer Vehicule Service (`:8087`)** :
   - IntelliJ : Run `VehiculeServiceApplication` (`Backend/vehicule-service`)
   - Ou PowerShell :
     ```powershell
     cd "C:\Users\achre\Downloads\projet web distrubué\DriveAway\Backend\vehicule-service"
     .\mvnw.cmd spring-boot:run
     ```
4. **Démarrer API Gateway (`:8080`)** :
   - IntelliJ : Run `ApiGatewayApplication` (`Backend/api-gateway`)
   - Ou PowerShell :
     ```powershell
     cd "C:\Users\achre\Downloads\projet web distrubué\DriveAway\Backend\api-gateway"
     .\mvnw.cmd spring-boot:run
     ```
5. **(Si démo en équipe sur Tailscale)** : Demander aux coéquipiers connectés de lancer **uniquement leurs microservices** (jamais un 2ᵉ Eureka ou une 2ᵉ Gateway) pointant vers `EUREKA_SERVER_URL=http://100.78.116.80:8761/eureka/`.
6. **Garder un terminal prêt** pour lancer une **2ᵉ instance de `vehicule-service` sur le port `8097`** pendant l'étape Load Balancing :
   ```powershell
   cd "C:\Users\achre\Downloads\projet web distrubué\DriveAway\Backend\vehicule-service"
   .\mvnw.cmd spring-boot:run "-Dspring-boot.run.arguments=--server.port=8097"
   ```

---

## 2. Tous les Liens à Pré-Ouvrir (Onglets Navigateur dans l'Ordre)

Prépare **une fenêtre de navigateur dédiée** avec ces onglets déjà ouverts dans cet ordre exact :

| Onglet # | Nom / Rôle | URL Exacte à Ouvrir | Ce que ça démontre |
| :---: | :--- | :--- | :--- |
| **1** | **Eureka Dashboard** | `http://localhost:8761` | Annuaire central, toutes les instances `UP`, IPs Tailscale `100.x`, lien vers `/actuator/info`. |
| **2** | **Gateway Control Center** | `http://localhost:8080/` | Tableau de bord temps réel (`LoggingGlobalFilter`), boutons Live Cluster Tester, latences, `host:port` cible. |
| **3** | **Backoffice Véhicules (via Gateway)** | `http://localhost:8080/backoffice` | Application Web Thymeleaf servie **derrière la Gateway** (`RewriteLocationResponseHeader` + images `/uploads/**`). |
| **4** | **Portail Swagger Unifié** | `http://localhost:8080/swagger-ui.html` | **1 seul Swagger** pour les 6 microservices via `springdoc-openapi-starter-webflux-ui`. |
| **5** | **Actuator Health Custom** | `http://localhost:8087/actuator/health` | Sonde personnalisée `vehiculeFleet` (`totalVehicules`, `vehiculesDisponibles`, `uploadsStorageReady`) + état DB. |
| **6** | **Actuator Routes Gateway** | `http://localhost:8080/actuator/gateway/routes` | Les 8 routes dynamiques `lb://` + filtres `CircuitBreaker` et `DedupeResponseHeader`. |
| **7** | **RabbitMQ Management UI** | `http://localhost:15672/#/queues` | Queues durables (`vehicule.queue`, `vehicule.immobilise`, `location.terminee`, `paiementQueue`), consumers actifs, messages live. |
| **8** | **H2 Console (Database-per-Service)** | `http://localhost:8087/h2-console` | Base isolée `jdbc:h2:mem:vehiculedb` (`sa`, mot de passe vide). |

### Liens API & Coéquipiers (tous via le point d'entrée unique Gateway `:8080`)

| Microservice | Port direct | URL Principale via API Gateway (`:8080`) | URL Swagger via Gateway |
| :--- | :---: | :--- | :--- |
| **Vehicule (Achref)** | `8087` | `http://localhost:8080/api/vehicules` & `/api/categories` | `http://localhost:8080/vehicule-service/v3/api-docs` |
| **Facturation (Malek)** | `8083` | `http://localhost:8080/api/factures` & `/facturation-service/test-facturation.html` | `http://localhost:8080/facturation-service/v3/api-docs` |
| **Réservation (Nouha)** | `8082` | `http://localhost:8080/api/reservations` & `/api/reservations/contrats` | `http://localhost:8080/reservation-service/v3/api-docs` |
| **Agence (Mahmoud)** | `8085` | `http://localhost:8080/api/agences` & `/api/agences/points` | `http://localhost:8080/agence-service/v3/api-docs` |
| **Maintenance (Farah)** | `8086` | `http://localhost:8080/api/maintenance/interventions` & `/immobilisations` | `http://localhost:8080/maintenance-service/v3/api-docs` |
| **Utilisateur (Wissal)** | `8081` | `http://localhost:8080/api/users` & `/api/profils` | `http://localhost:8080/utilisateur-service/v3/api-docs` |

> **Astuce :** Importer aussi [`DriveAway_API_Gateway.postman_collection.json`](file:///C:/Users/achre/Downloads/projet%20web%20distrubué/DriveAway/Documentation/DriveAway_API_Gateway.postman_collection.json) dans Postman avant la séance (pour tester `POST`, `PATCH`, Actuator `/loggers` et Circuit Breaker en 1 clic).

---

## 3. Script Pas-à-Pas de la Présentation (Minute 0 à Minute 10)

### Étape 1 (0:00 – 1:00) — Introduction Architecture & Microservice Métier (`vehicule-service`)
- **Ouvre :** Onglet **3** (`http://localhost:8080/backoffice`) puis Onglet **8** (`http://localhost:8087/h2-console`).
- **Ce que tu dis :**
  > *« Bonjour Madame. Voici DriveAway, notre plateforme de location de véhicules en architecture microservices sous Spring Boot 3.2.5 et Spring Cloud 2023.0.1. Chaque microservice possède sa propre base de données isolée (Database-per-Service). Mon périmètre couvre trois briques : le microservice `vehicule-service`, le serveur de découverte `eureka-server`, et l'`api-gateway` centrale pour toute l'équipe. »*
- **Ce que tu fais :**
  - Montre rapidement le Backoffice (`http://localhost:8080/backoffice`) : 7 véhicules et 5 catégories déjà initialisés (`data.sql`).
  - Montre dans le code : `VehiculeController.java` (`/api/vehicules`, CRUD, pagination `/page`, `PATCH /{id}/statut`, `PATCH /{id}/kilometrage`, stats) et `VehiculeResponse.java` (DTO `record`, aucune entité JPA exposée directement).
  - **Bonus à souligner :** En plus de l'API REST, le service intègre un Backoffice Thymeleaf complet avec upload d'images (`/uploads/**`) et `ProblemDetail` (RFC 7807) pour les erreurs `404` / `409`.

---

### Étape 2 (1:00 – 2:30) — Atelier 1 : Netflix Eureka & Réseau Multi-PC (Tailscale)
- **Ouvre :** Onglet **1** (`http://localhost:8761`).
- **Ce que tu dis :**
  > *« Pour éviter les adresses IP en dur entre les PCs des 6 membres de l'équipe, tout le monde s'enregistre dynamiquement sur notre serveur Eureka (`@EnableEurekaServer`). »*
- **Ce que tu fais :**
  - Montre `API-GATEWAY` et `VEHICULE-SERVICE` (plus les services des coéquipiers connectés) en statut **`UP`** dans Eureka.
  - Passe la souris / clique sur le lien `vehicule-service:8087` -> il ouvre `/actuator/info` grâce à `management.info.env.enabled: true` et `info.app.*`.
- **Dans le code (si la prof demande) :**
  - [`EurekaServerApplication.java`](file:///C:/Users/achre/Downloads/projet%20web%20distrubué/DriveAway/Backend/eureka-server/src/main/java/com/driveaway/eureka/EurekaServerApplication.java) (`@EnableEurekaServer`).
  - [`eureka-server/application.yml`](file:///C:/Users/achre/Downloads/projet%20web%20distrubué/DriveAway/Backend/eureka-server/src/main/resources/application.yml) :
    - `register-with-eureka: false`, `fetch-registry: false`
    - `enable-self-preservation: false` + `eviction-interval-timer-in-ms: 5000` (pour réagir vite si un service tombe en démo)
    - **Bonus `spring.cloud.inetutils`** : ignore les cartes virtuelles (`VMnet.*`, `VMware.*`, `vEthernet.*`) et privilégie le réseau Tailscale (`100.*`) pour que les 6 PCs distants communiquent réellement ensemble.

---

### Étape 3 (2:30 – 4:00) — Atelier 2 : Observabilité Actuator, `VehiculeFleetHealthIndicator` & `/loggers`
- **Ouvre :** Onglet **5** (`http://localhost:8087/actuator/health`) + `http://localhost:8087/actuator/info` + `http://localhost:8087/actuator/metrics/http.server.requests`.
- **Ce que tu dis :**
  > *« Nous avons configuré Actuator et relié son healthcheck à Eureka (`eureka.client.healthcheck.enabled=true`). En plus des sondes standards, j'ai développé un `HealthIndicator` métier personnalisé et activé `/actuator/loggers` pour modifier les logs à chaud sans redémarrer. »*
- **Ce que tu fais :**
  1. Montre dans `http://localhost:8087/actuator/health` le bloc **`vehiculeFleet`** avec `totalVehicules`, `vehiculesDisponibles`, `totalCategories`, `uploadsStorageReady: true`.
  2. **(Optionnel ultra-impressionnant en 15s)** Change le niveau de log à chaud via PowerShell ou Postman :
     ```powershell
     Invoke-RestMethod -Method Post -Uri "http://localhost:8087/actuator/loggers/com.driveaway.vehicule" -ContentType "application/json" -Body '{"configuredLevel":"DEBUG"}'
     ```
     Puis vérifie sur `http://localhost:8087/actuator/loggers/com.driveaway.vehicule` que `effectiveLevel` est passé à `"DEBUG"`.
  3. Explique aussi `management.health.rabbit.enabled=false` (évite de marquer le microservice `DOWN` dans Eureka quand RabbitMQ n'est pas allumé en dev).
- **Dans le code :** [`VehiculeFleetHealthIndicator.java`](file:///C:/Users/achre/Downloads/projet%20web%20distrubué/DriveAway/Backend/vehicule-service/src/main/java/com/driveaway/vehicule/health/VehiculeFleetHealthIndicator.java).

---

### Étape 4 (4:00 – 5:30) — Atelier 6 : API Gateway Réactive, Routage Dynamique & Control Center
- **Ouvre :** Onglet **2** (`http://localhost:8080/`) et Onglet **6** (`http://localhost:8080/actuator/gateway/routes`).
- **Ce que tu dis :**
  > *« L'API Gateway tourne sur Spring WebFlux / Netty (architecture réactive non-bloquante). C'est le point d'entrée unique : le client appelle uniquement le port 8080. Elle combine le Discovery Locator automatique (`discovery.locator.enabled=true`) et des routes explicites `lb://` pour les 6 microservices. »*
- **Ce que tu fais :**
  1. Montre les routes sur `http://localhost:8080/actuator/gateway/routes`.
  2. Reviens sur `http://localhost:8080/` et clique sur les boutons **Test `/api/vehicules`**, **Test `/api/categories`** et **Open Backoffice UI** -> la professeure voit en direct la table **Live Request Audit Stream** se remplir avec : Méthode, Chemin, IP Client, Service Cible résolu (`host:port`), Statut HTTP et Latence en `ms`.
  3. Ajoute rapidement un véhicule ou une catégorie dans `http://localhost:8080/backoffice` -> montre que la redirection `302` reste bien sur `localhost:8080` grâce à `RewriteLocationResponseHeader` + `server.forward-headers-strategy: framework`, et que `DedupeResponseHeader` empêche les doublons CORS.
- **Dans le code :**
  - [`LoggingGlobalFilter.java`](file:///C:/Users/achre/Downloads/projet%20web%20distrubué/DriveAway/Backend/api-gateway/src/main/java/com/driveaway/gateway/filter/LoggingGlobalFilter.java) (`GlobalFilter` retournant `Mono<Void>` + buffer `RECENT_LOGS`).
  - [`api-gateway/application.yml`](file:///C:/Users/achre/Downloads/projet%20web%20distrubué/DriveAway/Backend/api-gateway/src/main/resources/application.yml).

---

### Étape 5 (5:30 – 6:30) — Load Balancing Multi-Instances (`RandomLoadBalancer` vs `RoundRobin`)
- **Ouvre :** Terminal prêt avec la commande `--server.port=8097` + Onglet **1** (`:8761`) + Onglet **2** (`:8080/`).
- **Ce que tu dis :**
  > *« Par défaut, Spring Cloud LoadBalancer utilise Round-Robin. Conformément à l'atelier, j'ai configuré une stratégie personnalisée `RandomLoadBalancer` isolée uniquement pour `VEHICULE-SERVICE` (sans `@Configuration` globale), avec un cache TTL réduit à 10s pour observer la bascule en direct. »*
- **Ce que tu fais :**
  1. Lance l'instance #2 sur `8097` :
     ```powershell
     cd "C:\Users\achre\Downloads\projet web distrubué\DriveAway\Backend\vehicule-service"
     .\mvnw.cmd spring-boot:run "-Dspring-boot.run.arguments=--server.port=8097"
     ```
  2. Attends ~15–20s -> rafraîchis `http://localhost:8761` : montre **`VEHICULE-SERVICE — UP (2)`** (`8087` et `8097`).
  3. Attends 10s (`cache.ttl: 10s`), puis clique 6–8 fois sur **Test `/api/vehicules`** sur `http://localhost:8080/`.
  4. Montre dans le tableau Dashboard (`Target`) **ET** dans la console de l'API Gateway :
     `⚖️ [LOAD-BALANCER: RANDOM] Service=VEHICULE-SERVICE -> Selected=<IP>:8087` / `:8097` en alternance aléatoire !
- **Dans le code :** [`LoadBalancerConfig.java`](file:///C:/Users/achre/Downloads/projet%20web%20distrubué/DriveAway/Backend/api-gateway/src/main/java/com/driveaway/gateway/config/LoadBalancerConfig.java) et [`VehiculeLoadBalancerConfig.java`](file:///C:/Users/achre/Downloads/projet%20web%20distrubué/DriveAway/Backend/api-gateway/src/main/java/com/driveaway/gateway/config/VehiculeLoadBalancerConfig.java).

---

### Étape 6 (6:30 – 7:30) — Bonus Résilience : Circuit Breaker Resilience4j sur la Gateway
- **Ce que tu dis :**
  > *« En plus de l'atelier Gateway, nous avons protégé la route `/api/vehicules/**` par un Circuit Breaker Resilience4j réactif avec un TimeLimiter de 5s et un FallbackController dédié. »*
- **Ce que tu fais :**
  1. Coupe les deux instances de `vehicule-service` (`8087` et `8097`).
  2. Appelle `http://localhost:8080/api/vehicules` (ou clique sur **Test `/api/vehicules`**).
  3. Au lieu d'une page d'erreur `503` brute, la Gateway répond instantanément en JSON propre :
     ```json
     {
       "service": "VEHICULE-SERVICE",
       "message": "Service Véhicules temporairement indisponible (Circuit Breaker actif)",
       "degraded": true,
       "timestamp": "..."
     }
     ```
  4. **Relance `vehicule-service` (`:8087`) tout de suite après** pour la suite de la démo !
- **Dans le code :** [`FallbackController.java`](file:///C:/Users/achre/Downloads/projet%20web%20distrubué/DriveAway/Backend/api-gateway/src/main/java/com/driveaway/gateway/controller/FallbackController.java).

---

### Étape 7 (7:30 – 8:30) — Portail Swagger Unifié (`:8080/swagger-ui.html`) & Intégration Équipe
- **Ouvre :** Onglet **4** (`http://localhost:8080/swagger-ui.html`).
- **Ce que tu dis :**
  > *« Voici le portail Swagger unifié exposé directement par la Gateway : un seul point d'accès permet de consulter et tester les contrats OpenAPI de tous les microservices de l'équipe. »*
- **Ce que tu fais :**
  1. Sélectionne **`vehicule-service (Achref)`** en haut à droite -> exécute `GET /api/vehicules` (`Try it out` -> `Execute`) -> montre la réponse JSON (`idVehicule`, `immatriculation`, `marque`, `modele`, `statut`, `categorie`).
  2. Montre aussi les endpoints préparés pour l'inter-services (`PATCH /api/vehicules/{id}/statut`, `PATCH /api/vehicules/{id}/kilometrage`).
  3. Bascule dans le sélecteur sur les autres services lancés (ex. `facturation-service (Malek)`, `reservation-service (Nouha)`, etc.) ou montre la page de test Malek à travers la Gateway (`http://localhost:8080/facturation-service/test-facturation.html`) qui récupère tes véhicules en **synchrone via OpenFeign + Fallback Resilience4j**.

---

### Étape 8 (8:30 – 10:00) — Atelier RabbitMQ (Asynchrone Événementiel) & Erlang
- **Ouvre :** Onglet **7** (`http://localhost:15672/#/queues`) + console IntelliJ de `vehicule-service`.
- **Ce que tu dis :**
  > *« Pour éviter le couplage temporel sur les traitements longs ou entre services qui peuvent être temporairement hors ligne, nous utilisons RabbitMQ (qui tourne sur la VM Erlang/OTP pour la gestion massive de messages concurrents) avec `spring-boot-starter-amqp`. Voici nos queues durables partagées : `vehicule.queue`, `vehicule.immobilise` et `location.terminee`. »*
- **Ce que tu fais (2 tests ultra-clairs) :**
  1. **Flux direct (Producer -> Broker -> Consumer) :** Crée un véhicule via le Backoffice (`http://localhost:8080/backoffice/vehicules/new`) ou Swagger `POST /api/vehicules` -> montre dans la console `vehicule-service` :
     - `Notification envoyée à RabbitMQ [vehicule.queue] : Nouveau véhicule disponible : ...`
     - `NOUVELLE NOTIFICATION` (`Queue : vehicule.queue`) reçu par `VehiculeConsumer`.
  2. **Preuve de persistance asynchrone (Queue hors ligne) :**
     - Dans `http://localhost:15672/#/queues`, clique sur **`vehicule.immobilise`** (queue envoyée par Farah lors d'une panne/vidange).
     - Coupe brièvement `vehicule-service` (ou explique le scénario : le véhicule est immobilisé même si le service véhicules redémarre).
     - Clique **Publish message**, payload : `IMMOBILISATION | Véhicule=1 | Vidange`. Montre `Ready: 1`.
     - Redémarre `vehicule-service` : dès le boot, `VehiculeConsumer` consomme le message en console et `Ready` retombe à `0` !
- **Dans le code :** [`RabbitMQConfig.java`](file:///C:/Users/achre/Downloads/projet%20web%20distrubué/DriveAway/Backend/vehicule-service/src/main/java/com/driveaway/vehicule/config/RabbitMQConfig.java), [`VehiculeProducer.java`](file:///C:/Users/achre/Downloads/projet%20web%20distrubué/DriveAway/Backend/vehicule-service/src/main/java/com/driveaway/vehicule/producer/VehiculeProducer.java), [`VehiculeConsumer.java`](file:///C:/Users/achre/Downloads/projet%20web%20distrubué/DriveAway/Backend/vehicule-service/src/main/java/com/driveaway/vehicule/consumer/VehiculeConsumer.java).

---

### Étape 9 (10:00 – 10:30) — Conclusion : Ce qu'il reste (Keycloak & Docker sur 1 seul PC)
- **Ce que tu dis :**
  > *« Les prochaines et dernières étapes pour la livraison finale sont : (1) finaliser le merge de tous les microservices sur `main`, (2) activer **Keycloak (OAuth2/OIDC/JWT)** centralement sur l'`api-gateway` (*Edge Security* en WebFlux, sans dupliquer la sécurité dans chaque service), et (3) packager l'ensemble via un `docker-compose.yml` unique (MySQL, RabbitMQ, Keycloak, Eureka, Gateway, 6 microservices et Angular) permettant de lancer toute l'architecture d'une seule commande sur un seul PC. »*

---

## 4. Réponses Rapides aux Questions Classiques de la Professeure

| Question possible du jury | Réponse courte et précise |
| :--- | :--- |
| **« Pourquoi Erlang ? À quoi sert-il ? »** | RabbitMQ est écrit en **Erlang** et s'exécute sur la VM Erlang/OTP (*BEAM*), conçue pour des milliers de processus légers isolés et une haute tolérance aux pannes : c'est le moteur du broker de messages. |
| **« Différence entre OpenFeign et RabbitMQ ? »** | **OpenFeign** = **Synchrone HTTP** (le service appelant attend la réponse tout de suite, ex. Facturation ou Réservation vérifiant si un véhicule existe/est dispo). **RabbitMQ** = **Asynchrone événementiel** (*Fire-and-Forget*, ex. retour de location `location.terminee` ou immobilisation `vehicule.immobilise`, le message reste en file même si le destinataire redémarre). |
| **« Pourquoi `VehiculeLoadBalancerConfig` n'a pas `@Configuration` ? »** | En Spring Cloud LoadBalancer, une classe `@Configuration` scannée au niveau racine écraserait le LoadBalancer de **tous** les services. En omettant `@Configuration` et en la référençant via `@LoadBalancerClient(name = "VEHICULE-SERVICE")`, **seul** `VEHICULE-SERVICE` passe en `RandomLoadBalancer`, tandis que les autres gardent le `RoundRobinLoadBalancer`. |
| **« Pourquoi l'API Gateway est réactive (WebFlux) et pas MVC ? »** | Spring Cloud Gateway repose sur **Netty + Project Reactor (`Mono<Void>`)**. Les requêtes passent sans bloquer un thread par connexion (ex. `LoggingGlobalFilter` mesure la latence via `.then(Mono.fromRunnable(...))`). |
| **« Comment lancez-vous 6 microservices sans 6 PCs en soutenance finale ? »** | Grâce à **Docker Compose** : les variables `${EUREKA_SERVER_URL}` et `${SPRING_RABBITMQ_HOST}` sont déjà externalisées dans nos `application.yml`. En local on passe par Tailscale/localhost, et en Docker chaque conteneur résout simplement `http://eureka-server:8761/eureka/` et `rabbitmq` sur le même réseau bridge d'un seul PC. |
| **« Où placez-vous Keycloak et pourquoi ? »** | En **Edge Security** sur l'**API Gateway (`:8080`)** avec `spring-boot-starter-oauth2-resource-server` (`@EnableWebFluxSecurity`). Angular obtient le JWT auprès de Keycloak et l'envoie dans `Authorization: Bearer ...` ; la Gateway valide la signature JWT une seule fois à l'entrée. |
