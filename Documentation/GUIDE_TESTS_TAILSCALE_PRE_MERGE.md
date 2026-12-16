# Guide Complet de Tests Pré-Merge via Tailscale — DriveAway

> **Objectif :** Valider ensemble (via Tailscale + API Gateway `:8080` + Keycloak `:8089` + RabbitMQ `:5672` + `notification-service :8088`) que **tous les microservices communiquent sans collision ni bug** avant de faire le **merge final sur `main`** et la **Dockerisation**.
>
> **IP Tailscale du PC central (Achref) :** `100.78.116.80`  
> - **Eureka Dashboard :** `http://100.78.116.80:8761` (`defaultZone`: `http://100.78.116.80:8761/eureka/`)  
> - **API Gateway (Point d'entrée unique) :** `http://100.78.116.80:8080`  
> - **Keycloak (OAuth2 / JWT Security Only) :** `http://100.78.116.80:8089` (realm: `driveaway`)  
> - **Swagger Unifié :** `http://100.78.116.80:8080/swagger-ui.html`  
> - **Notification Common Service (Flask + MongoDB) :** `http://100.78.116.80:8088`  
> - **RabbitMQ Management UI :** `http://100.78.116.80:15672` (en local: `guest` / `guest`)

---

## 1. Pré-Requis Immédiats par Membre (Avant de Tester)

### A. Sur le PC d'Achref (Serveur Central)
1. **Keycloak (`:8089`) :**
   ```powershell
   & "c:\Users\achre\Downloads\projet web distrubué\DriveAway\Documentation\keycloak\Run-Keycloak.cmd"
   ```
   *(Lance Keycloak avec `--http-host=0.0.0.0 --hostname-strict=false` pour qu'il écoute sur Tailscale `100.78.116.80:8089` en plus de `localhost:8089`. Keycloak sert uniquement à la sécurité JWT/RBAC `ADMIN` & `CLIENT` — auto-inscription et reset-password désactivés pour ne pas toucher au métier de Wissal. Pour ouvrir la console Admin dans votre navigateur sur le PC d'Achref, utilisez `http://localhost:8089`; les coéquipiers appellent `http://100.78.116.80:8089/realms/driveaway/...` pour les tokens et la vérification JWT).*
2. **Notification Common Service (`:8088`, Python Flask + MongoDB/mongomock + RabbitMQ consumer) :**
   ```powershell
   & "c:\Users\achre\Downloads\projet web distrubué\DriveAway\Backend\notification-service\Run-Notification.cmd"
   ```
3. **RabbitMQ (`:5672`) :** vérifiez que le service Windows RabbitMQ est démarré (`http://localhost:15672`).  
   > **Important si vos coéquipiers envoient leurs messages RabbitMQ vers VOTRE PC :** dans `http://localhost:15672/#/users`, créez un utilisateur dédié (ex. `driveaway` / `driveaway123`, tag `administrator`, permissions `.*` sur vhost `/`), car l'utilisateur `guest` n'est autorisé qu'en `localhost` ! Sinon, chaque coéquipier peut laisser son propre RabbitMQ local pour tester ses queues en local.
4. **IntelliJ (ordre de démarrage) :**
   - `EurekaServerApplication` (`:8761`)
   - `VehiculeServiceApplication` (`:8087`)
   - `ApiGatewayApplication` (`:8080`)

### B. Ce que Chaque Coéquipier Doit Faire sur Son PC (`git pull` + Lancement Tailscale)

| Coéquipier | Service & Port | IP Tailscale attendue | Commandes exactes sur son PC |
|---|---|---|---|
| **Nouha** | `reservation-service` (`:8082`) | `100.94.170.81` | `git pull origin reservation-service` -> MySQL démarré (`3307`, `reservation_db`) -> `cd Backend\reservation-service` -> `$env:EUREKA_SERVER_URL="http://100.78.116.80:8761/eureka/"` -> `.\mvnw.cmd spring-boot:run` |
| **Farah** | `maintenance-service` (`:8086`) | `100.103.248.32` | `git pull origin maintenance` -> lancer depuis IntelliJ (car `mvnw` demande `JAVA_HOME`) avec env `EUREKA_SERVER_URL=http://100.78.116.80:8761/eureka/` |
| **Malek** | `facturation-service` (`:8083`) | `100.92.208.91` | **`git pull origin facturation`** *(obligatoire : corrections SQL/Keycloak/POM poussées)* -> `cd Backend\facturation-service` -> `.\mvnw.cmd clean package -DskipTests` -> `$env:EUREKA_SERVER_URL="http://100.78.116.80:8761/eureka/"` ; `$env:KEYCLOAK_JWK_SET_URI="http://100.78.116.80:8089/realms/driveaway/protocol/openid-connect/certs"` -> `.\Lancer-Facturation.cmd` |
| **Mahmoud** | `agence-service` (`:8085`) | *(sa `100.x`)* | **`git pull origin agence-service`** *(obligatoire : `/agence-backoffice` + OpenAPI `/` poussés)* -> `cd Backend\agence-service` -> `$env:EUREKA_SERVER_URL="http://100.78.116.80:8761/eureka/"` -> `.\mvnw.cmd spring-boot:run` |
| **Wissal** | `utilisateur-service` (`:8081`) | `100.105.212.117` | `git pull origin user` -> **RabbitMQ local doit être démarré** *(sinon erreur — voir Bug #1 ci-dessous)* -> lancer depuis IntelliJ avec env `EUREKA_SERVER_URL=http://100.78.116.80:8761/eureka/` |

> **Vérification 0 (Obligatoire) :** Ouvrez `http://100.78.116.80:8761` -> les **8 services** doivent afficher **`UP`** avec leur IP `100.x` (pas `192.168.56.x` ni `VMware`) et des ports distincts (`8080`, `8081`, `8082`, `8083`, `8085`, `8086`, `8087`, `8088`).

---

## 2. Règles Keycloak Rapides (Pour Tous les Tests via Gateway `:8080`)

| Identifiants Keycloak | Rôle | Accès autorisés via `:8080` |
|---|---|---|
| *(Sans token)* | Anonyme | Public uniquement : `GET /api/vehicules/**`, `GET /api/categories/**`, `GET /api/agences/**`, `/actuator/**`, `/swagger-ui/**` |
| `client` / `client123` | **`CLIENT`** | Front-Office : `/api/reservations/**`, `/api/factures/**`, `/api/paiements/**`, `/api/cautions/**`, `/api/users/**`, `/api/profils/**`, `GET`/`PATCH` `/api/notifications/**` |
| `admin` / `admin123` | **`ADMIN`** | Tout + Backoffice (`/backoffice/**`, `/agence-backoffice/**`, `/api/gateway/**`, `/api/maintenance/**`, `POST/PUT/PATCH/DELETE` catalogue & agences, `/api/factures/stats`, `/api/users/*/bloquer`, `/activer`, `POST /api/notifications/**`, `DELETE`) |

**Récupérer les 2 tokens en PowerShell (ou Folder 9 dans Postman) :**
```powershell
$kc = "http://100.78.116.80:8089/realms/driveaway/protocol/openid-connect/token"
$clientJwt = (Invoke-RestMethod -Method POST -Uri $kc -ContentType "application/x-www-form-urlencoded" -Body "grant_type=password&client_id=driveaway-gateway&client_secret=driveaway-gateway-secret&username=client&password=client123").access_token
$adminJwt  = (Invoke-RestMethod -Method POST -Uri $kc -ContentType "application/x-www-form-urlencoded" -Body "grant_type=password&client_id=driveaway-gateway&client_secret=driveaway-gateway-secret&username=admin&password=admin123").access_token
```

---

## 3. Plan de Tests Croisés via Tailscale (Ce qu'il Faut Tester)

### Test 1 — Vérification de Base & RBAC Keycloak sur Chaque Service (Postman ou PowerShell)
Importez [`Documentation/DriveAway_API_Gateway.postman_collection.json`](DriveAway_API_Gateway.postman_collection.json) (changez `gatewayUrl` en `http://100.78.116.80:8080` sur les PCs distants), récupérez les tokens via **Dossier 9**, puis vérifiez :

1. **Achref (`vehicule-service :8087`) :**
   - `GET /api/vehicules` sans token -> **`200`**
   - `GET /backoffice/vehicules` sans token -> **`401`**, avec `clientJwt` -> **`403`**, avec `adminJwt` -> **`200`**
2. **Nouha (`reservation-service :8082`) :**
   - `GET /api/reservations` sans token -> **`401`**, avec `clientJwt` -> **`200`**
3. **Farah (`maintenance-service :8086`) :**
   - `GET /api/maintenance/interventions` sans token -> **`401`**, avec `clientJwt` -> **`403`**, avec `adminJwt` -> **`200`**
   - `GET /api/maintenance/interventions/dashboard` avec `adminJwt` -> **`200`**
4. **Malek (`facturation-service :8083`) :**
   - `GET /api/factures` avec `clientJwt` -> **`200`** (plus d'erreur SQL 500 !)
   - `GET /api/factures/stats` avec `clientJwt` -> **`403`**, avec `adminJwt` -> **`200`**
5. **Mahmoud (`agence-service :8085`) :**
   - `GET /api/agences` sans token -> **`200`**
   - `GET /agence-backoffice` avec `clientJwt` -> **`403`**, avec `adminJwt` -> **`200`** (ne doit plus entrer en collision avec `/backoffice` d'Achref !)
6. **Wissal (`utilisateur-service :8081`) :**
   - `GET /api/users` sans token -> **`401`**, avec `clientJwt` -> **`200`**
   - `PUT /api/users/1/bloquer` avec `clientJwt` -> **`403`**, avec `adminJwt` -> **`200`**
7. **Notification Common Service (`notification-service :8088`) :**
   - `GET /api/notifications` avec `clientJwt` -> **`200`**
   - `POST /api/notifications` avec `clientJwt` -> **`403`**, avec `adminJwt` -> **`201`**

---

### Test 2 — Appels Synchrones Inter-Services (OpenFeign + Circuit Breaker)
1. **Facturation -> Véhicules :** `GET http://100.78.116.80:8080/api/factures/vehicules` (avec `clientJwt`) -> doit retourner les **7 véhicules d'Achref** (`vehicule-1`, immatriculation `TU-1234-AB`, etc.).
2. **Test CircuitBreaker :** arrêter temporairement `vehicule-service` chez Achref -> rappeler `GET /api/factures/vehicules` -> doit répondre **`200 OK` avec le catalogue fallback local** (jamais `500`), puis relancer `vehicule-service`.
3. **Agence -> Véhicules :** `GET http://100.78.116.80:8080/api/agences/1/vehicules-disponibles` (ou dans `/agence-backoffice/outils`) -> vérifie le retour OpenFeign sans erreur.
4. **Maintenance -> Véhicules + Réservations :** `POST /api/maintenance/interventions` (avec `adminJwt`) sur un véhicule existant (`idVehicule: 1`) -> vérifie l'appel Feign sans 500.
5. **⚠️ TEST CRITIQUE Réservation -> Véhicules (`PATCH /statut` & `/kilometrage`) :**
   - Testez le cycle complet de Nouha (`POST /api/reservations` -> `PATCH /confirmation` -> `POST /api/reservations/contrats` -> `PATCH /depart` -> `PATCH /retour`) **d'abord avec `clientJwt`**, puis avec **`adminJwt`**.
   - **Ce qu'il faut surveiller (Bug potentiel #4 ci-dessous) :** comme `FeignAuthConfig` recopie le JWT de l'appelant vers `vehicule-service`, et que `vehicule-service` impose `ADMIN` sur `PATCH /api/vehicules/*/statut`, un appel fait avec **`clientJwt`** au moment du départ/retour risque de déclencher un **`403` intercepté par le fallback de Nouha** (le statut du véhicule ne changera pas), alors qu'avec `adminJwt` il passera à `200` ! Testez-le pour confirmer qui déclenche `/depart` & `/retour` (Front-Office Client ou Backoffice Admin).

---

### Test 3 — Asynchrone RabbitMQ -> `notification-service` (`:8088`) & Queues Métiers
1. Ouvrir `http://100.78.116.80:15672/#/queues` et vérifier la création/consommation des queues :
   - `notification.user` / `driveaway.notifications` *(écoutées par `notification-service :8088`)*
   - `utilisateur.queue` *(écoutée par `utilisateur-service :8081`)*
   - `paiementQueue` *(publiée par `facturation-service :8083`, lue par `paiement-consumer-test`)*
   - `location.terminee` *(écoutée par `vehicule-service :8087` & `maintenance-service :8086`)*
   - `vehicule.queue`, `vehicule.immobilise`, `agence.queue`
2. Vérifier que les événements publiés vers `notification.user` apparaissent bien dans `GET http://100.78.116.80:8080/api/notifications` (avec `clientJwt` ou `adminJwt`).

---

### Test 4 — Swagger Unifié & Load Balancing
1. Ouvrir `http://100.78.116.80:8080/swagger-ui.html` -> changer le menu déroulant en haut à droite pour chacun des **7 services** -> vérifier que la spec charge (`200`) et que `Servers` vaut `/` (pas `localhost:808x`).
2. Sur le PC d'Achref, lancer une 2ᵉ instance (`SERVER_PORT=8097` pour Véhicules et `PORT=8098` pour Notifications), envoyer 10 requêtes via `:8080` et vérifier le dashboard `http://100.78.116.80:8080/` (requiert `adminJwt` si appelé en API `/api/gateway/logs`).

---

## 4. Liste des Bugs Connus de Wissal & Bugs Potentiels à Vérifier Avant le Merge

### 🔴 Bugs Confirmés sur la Branche de Wissal (`origin/user` — `de524db`)
1. **Bug #1 — `409 Conflict` transformé en `400 Bad Request` via HTTP (`GlobalExceptionHandler.java`) :**
   - **Cause :** `UserService.ajouterUser(...)` lance `new ResponseStatusException(HttpStatus.CONFLICT, "Email déjà utilisé")` et `afficherUser(...)` lance `NOT_FOUND`. Mais `ResponseStatusException` hérite de `RuntimeException`, donc `@ExceptionHandler(RuntimeException.class)` dans `GlobalExceptionHandler` l'intercepte et retourne **`400 Bad Request`** au lieu de **`409 Conflict`** !
   - **Comment reproduire pendant le test :** envoyer 2 fois `POST http://100.78.116.80:8080/api/users` avec le même e-mail -> observez si la réponse HTTP est `400` au lieu de `409`. *(Ses tests JUnit n'ont pas vu le bug car ils appelaient `userService.ajouterUser()` en Java direct sans passer par `MockMvc`).*
   - **Correction simple pour Wissal :** ajouter `@ExceptionHandler(ResponseStatusException.class)` dans `GlobalExceptionHandler` qui retourne `ex.getStatusCode()` et `ex.getReason()` (ou `throw ex;`).
2. **Bug #2 — Crash si RabbitMQ est arrêté (`UserService.java` & `ProfilService.java`) :**
   - **Cause :** Wissal a bien mis un `try/catch AmqpException` dans `UserNotificationProducer`, **mais** `UserService` (`ajouterUser`, `bloquerUser`, `activerUser`) et `ProfilService` (`verifierKycProfil`, `controlerExpirationPermisEtAlerter`) appellent encore `rabbitTemplate.convertAndSend(...)` directement sans `try/catch` !
   - **Symptôme au test :** si RabbitMQ est coupé ou inaccessible (`SPRING_RABBITMQ_HOST` mauvais), créer/bloquer un utilisateur ou lancer un contrôle KYC renvoie une erreur **`400`/`500` AmqpConnectException**.
   - **Correction simple pour Wissal :** utiliser `userNotificationProducer` partout ou entourer `rabbitTemplate.convertAndSend` d'un `try { ... } catch (AmqpException ex) { log.warn(...); }`.
3. **Bug #3 — `OpenApiConfig` manquant dans `utilisateur-service` :**
   - **Symptôme au test :** dans le Swagger Unifié (`:8080/swagger-ui.html`), les appels "Try it out" sur `utilisateur-service` peuvent viser `http://localhost:8081` (ou l'URL du navigateur sans serveur `/`). Ajouter un `OpenApiConfig` avec `.servers(List.of(new Server().url("/")))`.
4. **Attention sur `mvn test` sous PowerShell (`origin/user` et `origin/maintenance`) :**
   - Leurs `mvnw.cmd` échouent si `$env:JAVA_HOME` n'est pas défini dans le terminal (contrairement au `mvnw.cmd` de `vehicule-service` qui auto-détecte le JDK IntelliJ). Lancer depuis IntelliJ ou définir `$env:JAVA_HOME`.

### 🟡 Autres Bugs Potentiels à Surveiller sur l'Ensemble du Cluster
5. **Propagation `CLIENT` JWT sur `PATCH /api/vehicules/{id}/statut` (Nouha -> Achref) :**
   - `vehicule-service` restreint `PATCH /api/vehicules/**` à `ADMIN`, tandis que `reservation-service` (`FeignAuthConfig`) propage le token de l'utilisateur courant. Tester si un `CLIENT` qui déclenche un workflow modifiant le statut véhicule reçoit un fallback au lieu de mettre à jour le véhicule (auquel cas il faudra autoriser les départs/retours côté admin ou ajuster la règle `PATCH /api/vehicules/*/statut` en cohérence métier).
6. **RabbitMQ distribué entre PCs via Tailscale :**
   - Par défaut, les coéquipiers ont `SPRING_RABBITMQ_HOST=localhost`. Ils publient donc sur **leur propre RabbitMQ local** (pas sur celui d'Achref), ce qui fait que `notification-service` (qui écoute `localhost:5672` chez Achref) ne verra leurs messages que si :
     - soit ils passent `$env:SPRING_RABBITMQ_HOST="100.78.116.80"` avec un compte RabbitMQ non-`guest` créé sur le PC d'Achref,
     - soit on teste la chaîne complète en local / Docker une fois tout mergé sur `main`.
7. **Page statique `test-facturation.html` de Malek via Gateway :**
   - Ouvrir `http://100.78.116.80:8080/facturation-service/test-facturation.html` renvoie bien `200`, mais les clics JS dans cette page HTML n'envoient pas de header `Authorization: Bearer ...` (donc ils reçoivent `401` via `:8080`). Utiliser **Postman (Dossier 2 + token)** pour tester Malek à travers la Gateway sécurisée, ou ouvrir `http://100.92.208.91:8083/test-facturation.html` avec `SECURITY_ENABLED=false` uniquement pour tester l'HTML standalone.
8. **Clés `KEYCLOAK_JWK_SET_URI` pour Malek à travers Tailscale :**
   - `facturation-service` valide maintenant les JWT Keycloak en local (`http://localhost:8089/...` par défaut). Comme Malek tourne sur son propre PC (`100.92.208.91`), il doit lancer son JAR avec `$env:KEYCLOAK_JWK_SET_URI="http://100.78.116.80:8089/realms/driveaway/protocol/openid-connect/certs"` (ou `SECURITY_ENABLED=false` en attendant le merge sur `main` si la Gateway seule vérifie le JWT).

---

## 5. Checklist Rapide "Go / No-Go" Avant Merge sur `main`

- [ ] Les **8 services** sont `UP` simultanément dans `http://100.78.116.80:8761` avec IP `100.x`.
- [ ] Keycloak `401` (anonyme) / `403` (`CLIENT` sur admin) / `200` (`ADMIN`) vérifié sur les endpoints principaux.
- [ ] `GET /api/factures/vehicules`, `/api/agences/1/vehicules-disponibles` (et `/agence-backoffice`), `/api/maintenance/interventions/dashboard`, `/api/reservations` répondent sans `500`.
- [ ] `notification-service` (`:8088`) reçoit un message RabbitMQ et le renvoie dans `GET /api/notifications`.
- [ ] Wissal corrige **Bug #1 (`GlobalExceptionHandler` `ResponseStatusException`)** et **Bug #2 (`try/catch AmqpException`)** + `OpenApiConfig` sur `origin/user` *(ou Achref l'applique juste avant/au moment du merge)*.
- [ ] **Feu vert -> On merge les 8 branches sur `main`, on re-teste sur 1 seul PC + Angular `ng build`, puis on passe à Docker (`docker-compose.yml`) !**
