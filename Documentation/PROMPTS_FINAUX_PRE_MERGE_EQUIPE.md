# Prompts Finaux Pré-Merge pour les 5 Coéquipiers — DriveAway (Audit au 14/12/2026)

> **Contexte :** Avant le merge final sur `main`, **Keycloak (`26.8.2`)** avec rôles (`ADMIN`, `CLIENT`) est en place sur `api-gateway` (`:8080`) + `vehicule-service` (`:8087`), et le **microservice commun `Backend/notification-service`** est implémenté en **Python / Flask + MongoDB + RabbitMQ + Eureka (`:8088`)**.  
> Voici **exactement ce que chaque coéquipier doit encore corriger sur SA propre branche** (rien d'autre), prêt à copier-coller dans son IA.

---

## 1. Wissal — Branche `user` (`Backend/utilisateur-service :8081`)

### État actuel sur `origin/user` (`7b59e42`)
- **Déjà bon :** structure propre sous `Backend/utilisateur-service`, Spring Boot `3.2.5`, Spring Cloud `2023.0.1`, `springdoc 2.5.0`, `validation`, `amqp`, `GlobalExceptionHandler`, champs `keycloakId` & `role` ajoutés sur `User`, `@CrossOrigin("*")` retiré, `application.properties` propre avec env vars & Actuator.
- **3 points précis à corriger avant merge :**
  1. **Collision de queue RabbitMQ dans `UserNotificationListener` :** écoute actuellement `"notification.user"`, qui est la queue officielle du microservice commun Flask+MongoDB (`notification-service :8088`). Avoir deux consommateurs sur `"notification.user"` divise les messages en 2 et vole des notifications ! Il faut renommer sa queue d'écoute en `"utilisateur.queue"` (et optionnellement publier vers `"notification.user"` lors de la création/blocage d'un utilisateur).
  2. **`UserServiceApplicationTests` incomplet :** n'a ni `"eureka.client.enabled=false"` ni `"spring.rabbitmq.listener.simple.auto-startup=false"` (risque d'échec `mvn test` hors-ligne), et ne teste pas encore les endpoints/métiers.
  3. **Polissage `UserService` & endpoint Keycloak :** `ajouterUser` renvoie `"Email déjà utilisé"` en `RuntimeException` (`400`) au lieu de `409 Conflict`, `modifierUser` ne met pas à jour `keycloakId`/`role`, et il manque `GET /api/users/keycloak/{keycloakId}` (ou par email) pour lier facilement les comptes Keycloak au profil métier/permis.

### Prompt IA prêt à copier-coller pour Wissal

```text
Tu travailles sur la branche `user` (`Backend/utilisateur-service`) du projet DriveAway.
La majorité du travail est déjà très propre, mais j'ai besoin que tu corriges ces 4 points précis avant le merge final sur `main` :

1. ÉVITER LE VOL DE MESSAGES RABBITMQ (`UserNotificationListener.java`) :
   - Actuellement `UserNotificationListener` écoute `@Queue(name = "notification.user", durable = "true")`.
   - Problème : `"notification.user"` appartient désormais au microservice commun Flask + MongoDB `Backend/notification-service` (:8088). Deux consommateurs sur la même queue font du round-robin et volent la moitié des messages !
   - Change la queue consommée par `utilisateur-service` vers `"utilisateur.queue"` (durable = true).
   - (Optionnel bonus) Ajoute un `UserNotificationProducer` avec `RabbitTemplate` qui publie un JSON `{"destinataire": user.getEmail(), "titre": "Bienvenue sur DriveAway", "message": "...", "type": "INFO", "sourceService": "utilisateur-service"}` dans `"notification.user"` lors de la création ou du blocage d'un utilisateur (entouré d'un `try/catch AmqpException` pour ne jamais bloquer si RabbitMQ est arrêté).

2. CORRIGER LES TESTS (`UserServiceApplicationTests.java`) :
   - Ajoute sur `@SpringBootTest(properties = { "eureka.client.enabled=false", "spring.rabbitmq.listener.simple.auto-startup=false", "spring.rabbitmq.listener.direct.auto-startup=false" })` pour que `mvnw test` passe à 100% même sans Eureka ni RabbitMQ lancés.
   - Ajoute des tests (via `MockMvc` ou services) vérifiant : création utilisateur (`200`/`201`), email en doublon (`409`), blocage/activation (`bloquerUser`), et vérification de permis (`verifierPermis`).

3. CONFLIT `409` & LIAISON KEYCLOAK (`UserService.java` & `UserController.java`) :
   - Dans `UserService.ajouterUser(...)` : lance `new ResponseStatusException(HttpStatus.CONFLICT, "Email déjà utilisé")` (ou une exception dédiée mappée sur `409`) quand `existsByEmail` est vrai, au lieu d'un `RuntimeException` générique qui renvoie `400`.
   - Dans `UserService.modifierUser(...)` : permets aussi de mettre à jour `role` et `keycloakId` s'ils sont fournis.
   - Ajoute dans `UserController` : `GET /api/users/keycloak/{keycloakId}` (retournant le `User` correspondant ou `404`), et vérifie que les champs `keycloakId` et `role` fonctionnent avec Keycloak (`ADMIN` / `CLIENT`).

4. VÉRIFICATION :
   - Lance `.\mvnw.cmd clean test` dans `Backend/utilisateur-service` -> doit afficher `BUILD SUCCESS` avec 0 failure/error.
   - Vérifie `git status` : ne modifie aucun autre dossier en dehors de `Backend/utilisateur-service`, puis `git commit` et `git push`.
```

---

## 2. Farah — Branche `maintenance` (`Backend/maintenance-service :8086`)

### État actuel sur `origin/maintenance` (`002dd2d`)
- **Déjà bon :** `VehiculeDTO` (`idVehicule`), `VehiculeClientFallback`, `LocationConsumer`, `OpenApiConfig`, env vars Tailscale/Docker OK.
- **3 blocages CRITIQUES à nettoyer avant merge :**
  1. **`Backend/api-gateway/` et `Backend/vehicule-service/` encore présents :** ils écraseraient le code central d'Achref au merge.
  2. **`Backend/notification-user/` encore présent :** ce stub Spring Boot sur `:8088` entre en conflit direct avec le vrai microservice commun **Flask + MongoDB `Backend/notification-service` (`:8088`)** !
  3. **Tests & `notification.user` :** vérifier `.\mvnw.cmd clean test` sans erreur et vérifier qu'aucun `@CrossOrigin("*")` ne provoque de doublon CORS.

### Prompt IA prêt à copier-coller pour Farah

```text
Tu travailles sur la branche `maintenance` du projet DriveAway.
Techniquement `maintenance-service` est presque prêt, MAIS ma branche contient encore des dossiers en conflit qui bloquent le merge sur `main` :

1. SUPPRESSION OBLIGATOIRE DES DOUBLONS ET DE L'ANCIEN `notification-user` :
   - Supprime complètement le dossier `Backend/api-gateway/` (Achref maintient l'API Gateway officielle sur sa branche).
   - Supprime complètement le dossier `Backend/vehicule-service/` (Achref maintient `vehicule-service` officiel sur sa branche).
   - Supprime complètement le dossier `Backend/notification-user/` : le microservice commun officiel de notification est maintenant `Backend/notification-service` en Python / Flask + MongoDB sur le port 8088 (qui consomme déjà la queue RabbitMQ `"notification.user"` !).
   - Ne garde dans `Backend/` que **`Backend/maintenance-service/`** (supprime aussi les `.gitkeep` vides d'autres services si tu veux garder une branche ultra propre).

2. VÉRIFICATION DU CONTRAT RABBITMQ & CORS :
   - Vérifie dans `MaintenanceProducer` que les messages envoyés dans `"notification.user"` sont propres (texte ou JSON compatible avec le consumer Flask `notification-service` qui accepte les deux).
   - Vérifie dans `ImmobilisationController` et `InterventionController` qu'aucun `@CrossOrigin("*")` ne vient contredire la Gateway (`DedupeResponseHeader` + `allowCredentials: true`).
   - Vérifie dans `Backend/maintenance-service/src/main/resources/application.properties` que `eureka.client.enabled` / RabbitMQ sont tolérants en test (`management.health.rabbit.enabled=false`).

3. VÉRIFICATION DES TESTS & PUSH :
   - Lance `.\mvnw.cmd clean test` dans `Backend/maintenance-service` -> vérifie que TOUS les tests passent (`BUILD SUCCESS`).
   - Vérifie `git status` (vérifie que `target/`, `.idea/`, `Backend/api-gateway/`, `Backend/vehicule-service/` et `Backend/notification-user/` sont bien supprimés/ignorés) puis `git commit` et `git push`.
```

---

## 3. Mahmoud — Branche `agence-service` (`Backend/agence-service :8085`)

### État actuel sur `origin/agence-service` (`00a5031`)
- **Déjà bon :** doublons `api-gateway` & `eureka-server` supprimés, `VehiculeClient` + fallback, RabbitMQ Producer/Consumer, `inetutils`, carte Leaflet + OSRM tracking, Thymeleaf UI.
- **2 points précis à corriger avant merge :**
  1. **COLLISION DE ROUTE `/backoffice` AVEC ACHREF :** `BackofficeController` dans `agence-service` utilise `@RequestMapping("/backoffice")`. Or sur l'API Gateway centrale (`:8080`), `/backoffice/**` est déjà routé vers `VEHICULE-SERVICE` (Achref) !
  2. **OpenAPI Server URL + Tests :** vérifier que `mvn clean test` passe à 100% avec les nouveaux ajouts (`FleetTrackingService`), et ajouter `.servers(List.of(new Server().url("/")))` dans `OpenApiConfig.java` pour que Swagger UI via Gateway `:8080/swagger-ui.html` exécute les requêtes correctement.

### Prompt IA prêt à copier-coller pour Mahmoud

```text
Tu travailles sur la branche `agence-service` (`Backend/agence-service`) du projet DriveAway.
Ton service est super complet, il reste juste 2 détails précis à corriger avant le merge final :

1. ÉVITER LA COLLISION DE ROUTE `/backoffice` SUR L'API GATEWAY :
   - Dans `com.driveaway.agence.controller.BackofficeController`, tu as `@RequestMapping("/backoffice")`.
   - Problème : sur l'API Gateway centrale (:8080), `/backoffice/**` appartient déjà à `vehicule-service` (Achref) !
   - Renomme le mapping de ton `BackofficeController` (et tous les liens href / th:action / redirections `redirect:` dans `src/main/resources/templates/*.html` et `application.yml` `status-page-url-path` s'il y en a) de `/backoffice` vers `/agence-backoffice` !
   - Vérifie qu'un accès direct sur `http://localhost:8085/agence-backoffice` et via Gateway (`http://localhost:8080/agence-service/agence-backoffice` ou `/agence-backoffice`) fonctionne parfaitement sans rien casser côté API REST `/api/agences/**`.

2. SWAGGER GATEWAY & TESTS :
   - Dans `com.driveaway.agence.config.OpenApiConfig`, ajoute `.servers(List.of(new Server().url("/").description("Serveur courant (Direct ou API Gateway)")))` afin que le bouton "Try it out" dans `http://localhost:8080/swagger-ui.html` passe bien par la Gateway.
   - Vérifie que `.\mvnw.cmd clean test` dans `Backend/agence-service` passe à 100% (notamment que `FleetTrackingService` ne bloque pas les tests si OSRM externe est coupé).
   - Commit et push uniquement sur `agence-service`.
```

---

## 4. Malek — Branche `facturation` (`Backend/facturation-service :8083` + `Backend/paiement-consumer-test`)

### État actuel sur `origin/facturation` (`c01f45b`)
- **Déjà bon :** architecture Java très propre, `VehiculeClient` + fallback, `springdoc 2.5.0`, `test-facturation.html` corrigé (`generateUuid`), `BillingIntegrationTest`, `api-gateway` & `eureka-server` supprimés.
- **2 points précis à nettoyer avant merge :**
  1. **Fichiers résiduels à la racine du dépôt :** il reste un `pom.xml` parent à la racine, `.vscode/`, `AGENTS.md`, `"DriveAway — Atelier RabbitMQ"`, `Lancer-Facturation.cmd`, `README-RabbitMQ.md` à la racine du repo (alors que sur `main`, la racine ne doit contenir que `Backend/`, `Frontend/`, `Documentation/`, `README.md`).
  2. **OpenAPI Server URL + Notification / Keycloak readiness :** vérifier `OpenApiConfig` avec serveur relatif `/` (pas d'URL fixe `:8083`) et vérifier `mvn clean test` dans `Backend/facturation-service` et `Backend/paiement-consumer-test`.

### Prompt IA prêt à copier-coller pour Malek

```text
Tu travailles sur la branche `facturation` du projet DriveAway.
Ton refactoring dans `Backend/facturation-service` et `Backend/paiement-consumer-test` est nickel. Il reste juste ce petit ménage avant le merge sur `main` :

1. NETTOYAGE DE LA RACINE DU DÉPÔT (éviter les conflits sur `main`) :
   - À la racine du repo, ne garde PAS de `pom.xml` parent global ni de fichiers temporaires/spécifiques à la racine (`pom.xml`, `.vscode/`, `AGENTS.md`, `"DriveAway — Atelier RabbitMQ"`, `Lancer-Facturation.cmd`, `README-RabbitMQ.md`).
   - Déplace `Lancer-Facturation.cmd` et `README-RabbitMQ.md` (et ton `README.md` spécifique) à l'intérieur de `Backend/facturation-service/`.
   - Assure-toi que `Backend/facturation-service/pom.xml` et `Backend/paiement-consumer-test/pom.xml` héritent directement de `<parent>spring-boot-starter-parent:3.2.5</parent>` (autonomes, sans avoir besoin d'un `pom.xml` à la racine du repo) !

2. VÉRIFICATION SWAGGER & TESTS :
   - Ajoute un petit `OpenApiConfig` (ou vérifie `/v3/api-docs`) avec `.servers(List.of(new Server().url("/").description("Gateway ou Direct")))` pour que Swagger UI via `:8080/swagger-ui.html` exécute correctement "Try it out".
   - Lance `.\mvnw.cmd clean test` dans `Backend/facturation-service` ET dans `Backend/paiement-consumer-test` pour confirmer que les deux modules compilent et passent leurs tests de façon autonome.
   - Commit et push sur `facturation`.
```

---

## 5. Nouha — Branche `reservation-service` (`Backend/reservation-service :8082`)

### État actuel sur `origin/reservation-service` (`09d3104`)
- **Déjà bon :** structure parfaite sous `Backend/reservation-service`, `RabbitMQConfig` (`location.terminee`), `ReservationProducer`, `VehiculeClient` + `VehiculeClientFallbackFactory`, `UserClient`, `AgenceClient`, `GET /api/reservations/conflits`, tests d'intégration.
- **2 ajustements précis pour être 100% compatible avec Keycloak + Gateway Swagger :**
  1. **`OpenApiConfig.java` hardcode `localhost:8082` et `100.78.116.80:8080` :** ajouter `new Server().url("/")` en 1er choix pour que Swagger via `http://localhost:8080/swagger-ui.html` marche aussi en local sans IP Tailscale.
  2. **Propagation JWT OpenFeign vers `vehicule-service` :** `vehicule-service` est désormais protégé par Keycloak (`ROLE_ADMIN` sur `PATCH /api/vehicules/{id}/statut` et `/kilometrage`). Ajouter un petit `RequestInterceptor` Feign qui recopie le header `Authorization` entrant (quand présent via `RequestContextHolder`) évitera des `401` lors des appels avec token Keycloak.

### Prompt IA prêt à copier-coller pour Nouha

```text
Tu travailles sur la branche `reservation-service` (`Backend/reservation-service`) du projet DriveAway.
Ton service est déjà propre et prêt à 98%, il reste juste 2 petits ajustements avant le merge final :

1. SWAGGER UNIFIÉ VIA GATEWAY LOCALE (`OpenApiConfig.java`) :
   - Dans `com.driveaway.reservation.config.OpenApiConfig`, ajoute `new Server().url("/").description("Serveur courant (Gateway ou Direct)")` en PREMIÈRE position dans `.servers(...)` avant les URLs explicites, pour que "Try it out" depuis `http://localhost:8080/swagger-ui.html` fonctionne aussi bien en local que sur Tailscale ou Docker.

2. PROPAGATION DU TOKEN KEYCLOAK DANS OPENFEIGN (PRÉPARATION SÉCURITÉ) :
   - Achref a activé la sécurité Keycloak sur `api-gateway` et `vehicule-service` (les `PATCH /api/vehicules/{id}/statut` et `/kilometrage` demandent un JWT quand la sécurité est active).
   - Crée un `@Bean RequestInterceptor` (par ex. dans une classe `FeignAuthConfig`) qui vérifie `RequestContextHolder.getRequestAttributes()` : s'il y a une requête HTTP entrante contenant un header `Authorization`, le recopier automatiquement dans `requestTemplate.header("Authorization", authHeader)` vers `vehicule-service` (sans rien casser quand le token est absent dans les tests unitaires).

3. VÉRIFICATION :
   - Lance `.\mvnw.cmd clean test` dans `Backend/reservation-service` -> vérifie `BUILD SUCCESS` (0 failure/error).
   - Vérifie `git status` -> rien en dehors de `Backend/reservation-service`, puis `git commit` et `git push`.
```
