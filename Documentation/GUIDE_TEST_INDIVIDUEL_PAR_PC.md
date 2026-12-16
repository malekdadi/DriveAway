# Guide de Test Individuel par PC (Tailscale + API Gateway + Keycloak) — DriveAway

> **Règle d'or :** Envoyez à chaque coéquipier **uniquement sa fiche ci-dessous**.  
> Tous les tests passent par le **PC central d'Achref (`100.78.116.80`)** :  
> - **Eureka :** `http://100.78.116.80:8761` (`EUREKA_SERVER_URL=http://100.78.116.80:8761/eureka/`)  
> - **API Gateway :** `http://100.78.116.80:8080`  
> - **Keycloak :** `http://100.78.116.80:8089` (realm `driveaway`, `client`/`client123`, `admin`/`admin123` — écoutant sur `0.0.0.0:8089` pour Tailscale ; console Admin navigateur sur `http://localhost:8089`)  
> - **Swagger Unifié :** `http://100.78.116.80:8080/swagger-ui.html`  

---

## Bloc PowerShell Commun (Récupérer les Tokens Keycloak sur N'importe Quel PC)

Chaque coéquipier copie ces 3 lignes dans PowerShell avant ses tests Gateway :

```powershell
$gw = "http://100.78.116.80:8080"
$kc = "http://100.78.116.80:8089/realms/driveaway/protocol/openid-connect/token"
$clientJwt = (Invoke-RestMethod -Method POST -Uri $kc -ContentType "application/x-www-form-urlencoded" -Body "grant_type=password&client_id=driveaway-gateway&client_secret=driveaway-gateway-secret&username=client&password=client123").access_token
$adminJwt  = (Invoke-RestMethod -Method POST -Uri $kc -ContentType "application/x-www-form-urlencoded" -Body "grant_type=password&client_id=driveaway-gateway&client_secret=driveaway-gateway-secret&username=admin&password=admin123").access_token
```

---

## 1. Fiche Achref (`eureka :8761`, `gateway :8080`, `vehicule :8087`, `notification :8088`, `keycloak :8089`)

### Sur ton PC :
1. Garde **Keycloak (`:8089`)**, **`notification-service` (`:8088`)**, **`RabbitMQ` (`:5672`)**, et dans IntelliJ **`EurekaServerApplication` (`:8761`)**, **`VehiculeServiceApplication` (`:8087`)**, **`ApiGatewayApplication` (`:8080`)** allumés.
2. Vérifie `http://localhost:8761` -> tu dois voir les **8** services **`UP`** avec leur IP `100.x`.
3. Ouvre `http://localhost:8080/swagger-ui.html` -> teste le menu déroulant sur les 7 services.
4. Lance ce check rapide sur ton PC :
```powershell
$gw = "http://localhost:8080"
$kc = "http://localhost:8089/realms/driveaway/protocol/openid-connect/token"
$clientJwt = (Invoke-RestMethod -Method POST -Uri $kc -ContentType "application/x-www-form-urlencoded" -Body "grant_type=password&client_id=driveaway-gateway&client_secret=driveaway-gateway-secret&username=client&password=client123").access_token
$adminJwt  = (Invoke-RestMethod -Method POST -Uri $kc -ContentType "application/x-www-form-urlencoded" -Body "grant_type=password&client_id=driveaway-gateway&client_secret=driveaway-gateway-secret&username=admin&password=admin123").access_token

Invoke-RestMethod "$gw/api/vehicules" | Measure-Object | ForEach-Object { "Vehicules count: $($_.Count)" }
Invoke-RestMethod "$gw/api/notifications" -Headers @{Authorization="Bearer $clientJwt"} | Measure-Object | ForEach-Object { "Notifications count: $($_.Count)" }
(Invoke-WebRequest "$gw/backoffice/vehicules" -Headers @{Authorization="Bearer $adminJwt"} -UseBasicParsing).StatusCode
```
5. *(Bonus Load Balancing)* Lance un 2e `vehicule-service` (`$env:SERVER_PORT="8097"`) et un 2e `notification-service` (`$env:PORT="8098"`), envoie quelques requêtes via `:8080`, vérifie `http://localhost:8080/`, puis coupe `:8097`/`:8098` -> `0` erreur côté client.

---

## 2. Fiche Nouha (`reservation-service :8082`)

### A. Lancer sur le PC de Nouha :
```powershell
git pull origin reservation-service
# Vérifier que MySQL tourne sur le port 3307 (base reservation_db) et Tailscale actif
cd Backend\reservation-service
$env:EUREKA_SERVER_URL = "http://100.78.116.80:8761/eureka/"
.\mvnw.cmd spring-boot:run
```

### B. Tests locaux (sur son PC) :
- Health : `http://localhost:8082/actuator/health` -> `status: UP`
- Swagger : `http://localhost:8082/swagger-ui.html`
- Tests auto : `.\mvnw.cmd test` -> `79/79` OK

### C. Tests via Gateway + Keycloak (`http://100.78.116.80:8080`) :
```powershell
# Vérifier anonyme -> 401
try { Invoke-WebRequest "$gw/api/reservations" -UseBasicParsing } catch { [int]$_.Exception.Response.StatusCode }
# Lister avec CLIENT -> 200
Invoke-RestMethod "$gw/api/reservations" -Headers @{Authorization="Bearer $clientJwt"}
# Conflits & flotte via OpenFeign -> vehicule-service d'Achref (avec JWT propagé) -> 200
Invoke-RestMethod "$gw/api/reservations/conflits?vehiculeId=1" -Headers @{Authorization="Bearer $clientJwt"}
Invoke-RestMethod "$gw/api/reservations/statistiques/resume" -Headers @{Authorization="Bearer $adminJwt"}
```
- **Test critique à vérifier :** créer une réservation (`POST /api/reservations`), confirmer (`PATCH /{id}/confirmation`), créer contrat (`POST /contrats`), puis tester `PATCH /contrats/{id}/depart` et `PATCH /contrats/{id}/retour` avec **`clientJwt` vs `adminJwt`** pour confirmer que `PATCH /api/vehicules/{id}/statut` passe bien chez Achref sans tomber en fallback `403`.

---

## 3. Fiche Farah (`maintenance-service :8086`)

### A. Lancer sur le PC de Farah :
```powershell
git pull origin maintenance
```
Dans IntelliJ : lancer `MaintenanceServiceApplication` avec la variable d'environnement :
`EUREKA_SERVER_URL=http://100.78.116.80:8761/eureka/`

### B. Tests locaux (sur son PC) :
- Health : `http://localhost:8086/actuator/health` -> `status: UP`
- Swagger : `http://localhost:8086/swagger-ui.html`
- Tests auto (depuis IntelliJ ou avec `$env:JAVA_HOME` défini) : `12/12` OK

### C. Tests via Gateway + Keycloak (`http://100.78.116.80:8080`) :
```powershell
# CLIENT bloqué -> doit afficher 403
try { Invoke-WebRequest "$gw/api/maintenance/interventions" -Headers @{Authorization="Bearer $clientJwt"} -UseBasicParsing } catch { [int]$_.Exception.Response.StatusCode }
# ADMIN autorisé -> doit afficher 200
Invoke-RestMethod "$gw/api/maintenance/interventions" -Headers @{Authorization="Bearer $adminJwt"}
Invoke-RestMethod "$gw/api/maintenance/interventions/dashboard" -Headers @{Authorization="Bearer $adminJwt"}
```
- Créer une intervention (`POST /api/maintenance/interventions` avec `adminJwt`) sur `vehiculeId: 1` -> vérifier que `VehiculeClient` répond sans fallback et que `vehicule.immobilise` / `notification.user` s'envoient sur RabbitMQ.

---

## 4. Fiche Malek (`facturation-service :8083`)

### A. Lancer sur le PC de Malek (`git pull` OBLIGATOIRE — correctifs poussés) :
```powershell
git pull origin facturation
# Démarrer MySQL (XAMPP port 3306) et RabbitMQ local
cd Backend\facturation-service
.\mvnw.cmd clean package -DskipTests
$env:EUREKA_SERVER_URL = "http://100.78.116.80:8761/eureka/"
$env:KEYCLOAK_JWK_SET_URI = "http://100.78.116.80:8089/realms/driveaway/protocol/openid-connect/certs"
.\Lancer-Facturation.cmd
```

### B. Tests locaux (sur son PC) :
- Health : `http://localhost:8083/actuator/health` -> `status: UP` (`MySQL` ou `H2`)
- Swagger : `http://localhost:8083/swagger-ui.html`
- Tests auto : `.\mvnw.cmd test` (`5/5` OK) + dans `Backend\paiement-consumer-test` (`1/1` OK)

### C. Tests via Gateway + Keycloak (`http://100.78.116.80:8080`) :
```powershell
# 1. Liste factures avec CLIENT -> 200 (vérifier absence d'erreur SQL 500)
Invoke-RestMethod "$gw/api/factures" -Headers @{Authorization="Bearer $clientJwt"}
# 2. Catalogue véhicules via OpenFeign -> vehicule-service (7 voitures d'Achref)
Invoke-RestMethod "$gw/api/factures/vehicules" -Headers @{Authorization="Bearer $clientJwt"}
# 3. RBAC stats : CLIENT -> 403, ADMIN -> 200
try { Invoke-WebRequest "$gw/api/factures/stats" -Headers @{Authorization="Bearer $clientJwt"} -UseBasicParsing } catch { [int]$_.Exception.Response.StatusCode }
Invoke-RestMethod "$gw/api/factures/stats" -Headers @{Authorization="Bearer $adminJwt"}
```
- **Test CircuitBreaker :** demander à Achref de stopper 10s `vehicule-service`, relancer `/api/factures/vehicules` -> doit répondre `200` (catalogue fallback local), puis relancer `vehicule-service`.
- *(Note : `test-facturation.html` via `:8080` bloque les boutons JS avec `401` car la page statique n'a pas de login Keycloak — tester l'API via Postman/PowerShell avec token, ou en local direct `http://localhost:8083/test-facturation.html` avec `$env:SECURITY_ENABLED="false"`).*

---

## 5. Fiche Mahmoud (`agence-service :8085`)

### A. Lancer sur le PC de Mahmoud (`git pull` OBLIGATOIRE — `/agence-backoffice` poussé) :
```powershell
git pull origin agence-service
cd Backend\agence-service
$env:EUREKA_SERVER_URL = "http://100.78.116.80:8761/eureka/"
.\mvnw.cmd spring-boot:run
```

### B. Tests locaux (sur son PC) :
- Health : `http://localhost:8085/actuator/health` -> `status: UP`
- UI Backoffice renommée : `http://localhost:8085/agence-backoffice` (et `/agence-backoffice/carte`, `/agence-backoffice/outils`)
- Swagger : `http://localhost:8085/swagger-ui.html`
- Tests auto : `.\mvnw.cmd test` -> `7/7` OK

### C. Tests via Gateway + Keycloak (`http://100.78.116.80:8080`) :
```powershell
# 1. Public GET /api/agences (sans token) -> 200
Invoke-RestMethod "$gw/api/agences"
# 2. OpenFeign -> vehicule-service d'Achref
Invoke-RestMethod "$gw/api/agences/1/vehicules-disponibles"
# 3. Backoffice Agence protégé ADMIN : CLIENT -> 403, ADMIN -> 200 (aucune collision avec /backoffice d'Achref)
try { Invoke-WebRequest "$gw/agence-backoffice" -Headers @{Authorization="Bearer $clientJwt"} -UseBasicParsing } catch { [int]$_.Exception.Response.StatusCode }
(Invoke-WebRequest "$gw/agence-backoffice" -Headers @{Authorization="Bearer $adminJwt"} -UseBasicParsing).StatusCode
```

---

## 6. Fiche Wissal (`utilisateur-service :8081`)

### A. Lancer sur le PC de Wissal :
```powershell
git pull origin user
```
- **Important :** démarrer **RabbitMQ local** avant de lancer, puis démarrer `UserServiceApplication` dans IntelliJ avec :
  `EUREKA_SERVER_URL=http://100.78.116.80:8761/eureka/`

### B. Tests locaux (sur son PC) :
- Health : `http://localhost:8081/actuator/health` -> `status: UP`
- Swagger : `http://localhost:8081/swagger-ui.html`
- Tests auto (depuis IntelliJ ou avec `$env:JAVA_HOME` défini) : `3/3` OK

### C. Tests via Gateway + Keycloak (`http://100.78.116.80:8080`) :
```powershell
# 1. Anonyme -> 401
try { Invoke-WebRequest "$gw/api/users" -UseBasicParsing } catch { [int]$_.Exception.Response.StatusCode }
# 2. Lecture users avec CLIENT -> 200
Invoke-RestMethod "$gw/api/users" -Headers @{Authorization="Bearer $clientJwt"}
# 3. Créer un utilisateur -> 200
$u = Invoke-RestMethod -Method POST "$gw/api/users" -Headers @{Authorization="Bearer $clientJwt"} -ContentType "application/json" -Body '{"nom":"Test","prenom":"Tailscale","email":"tailscale.test@esprit.tn","telephone":"22113344","adresse":"Tunis","keycloakId":"kc-demo-1","role":"CLIENT"}'
# 4. Lookup Keycloak ID -> 200
Invoke-RestMethod "$gw/api/users/keycloak/kc-demo-1" -Headers @{Authorization="Bearer $clientJwt"}
# 5. Bloquer user : CLIENT -> 403, ADMIN -> 200
try { Invoke-WebRequest -Method PUT "$gw/api/users/$($u.idUser)/bloquer" -Headers @{Authorization="Bearer $clientJwt"} -UseBasicParsing } catch { [int]$_.Exception.Response.StatusCode }
Invoke-RestMethod -Method PUT "$gw/api/users/$($u.idUser)/bloquer" -Headers @{Authorization="Bearer $adminJwt"}
```

### D. Vérification des 2 Bugs Connus de Wissal :
1. **Re-poster le même email (`tailscale.test@esprit.tn`)** via `POST $gw/api/users` -> vérifier si le serveur renvoie `400 Bad Request` au lieu de `409 Conflict` (`GlobalExceptionHandler` `@ExceptionHandler(RuntimeException.class)` intercepte `ResponseStatusException`).
2. **Tester `POST /api/profils` puis `POST /api/profils/{id}/verifier-kyc` et `GET /api/profils/user/{userId}/eligibilite-location`** avec RabbitMQ démarré (car `UserService`/`ProfilService` appellent `rabbitTemplate.convertAndSend` sans `try/catch`).
