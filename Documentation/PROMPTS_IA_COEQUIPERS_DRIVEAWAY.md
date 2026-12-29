# Guide & Prompts IA Détaillés pour les Coéquipiers — DriveAway (ESPRIT AWD 2026-2027)

> **Usage :** Ce document contient un audit technique exact de chacune des 5 branches de l'équipe (vérifié sur `origin/*`), suivi d'un **prompt complet, autonome et prêt à copier-coller** pour l'assistant IA de chaque coéquipier afin d'aligner tout le monde sans casser l'architecture centrale (**Eureka `:8761` + API Gateway `:8080` + `vehicule-service :8087`** déjà poussés par Achref).

---

## 0. Contrat Architecture Globale (Référence Obligatoire pour Toute l'Équipe)

Avant d'exécuter les prompts individuels, toute l'équipe doit respecter ces invariants :

| Élément | Valeur / Contrat Officiel DriveAway |
| :--- | :--- |
| **Java / Spring Boot / Spring Cloud** | **Java 17**, **Spring Boot `3.2.5`**, **Spring Cloud `2023.0.1`** |
| **OpenAPI / Swagger UI** | `org.springdoc:springdoc-openapi-starter-webmvc-ui:2.5.0` (Gateway utilise `webflux-ui:2.5.0`) |
| **Serveur Eureka Central (Achref)** | Port `8761` — Tailscale : `http://100.78.116.80:8761/eureka/` — Paramétrable : `${EUREKA_SERVER_URL:http://100.78.116.80:8761/eureka/}` (Docker : `http://eureka-server:8761/eureka/`) |
| **API Gateway Centrale (Achref)** | Port `8080` — Seule l'API Gateway d'Achref (`Backend/api-gateway`) et son Eureka (`Backend/eureka-server`) doivent exister sur `main`. |
| **Unified Swagger UI (via Gateway)** | `http://localhost:8080/swagger-ui.html` lit `/vehicule-service/v3/api-docs`, `/agence-service/v3/api-docs`, `/maintenance-service/v3/api-docs`, `/facturation-service/v3/api-docs`, `/reservation-service/v3/api-docs`, `/utilisateur-service/v3/api-docs`. |
| **Routes API Gateway (`:8080`)** | `VEHICULE-SERVICE` (`8087`): `/api/vehicules/**`, `/api/categories/**`, `/backoffice/**`, `/uploads/**`<br>`AGENCE-SERVICE` (`8085`): `/api/agences/**`<br>`MAINTENANCE-SERVICE` (`8086`): `/api/maintenance/**`<br>`FACTURATION-SERVICE` (`8083`): `/api/factures/**`, `/api/paiements/**`, `/api/cautions/**`, `/api/stripe/webhook`, `/factures/**`, `/paiements/**`<br>`RESERVATION-SERVICE` (`8082`): `/api/reservations/**`<br>`UTILISATEUR-SERVICE` (`8081`): `/api/utilisateurs/**`, `/api/users/**`, `/api/profils/**`, `/api/auth/**` |
| **Contrat JSON `vehicule-service`** | `GET /api/vehicules/{id}` renvoie `VehiculeResponse` avec les champs **exacts** :<br>`idVehicule` (`Long`), `immatriculation` (`String`), `marque` (`String`), `modele` (`String`), `annee` (`Integer`), `kilometrage` (`Integer`), `statut` (`String`), `images` (`List<String>`), `categorie` (`CategorieResponse`).<br>Autres endpoints : `GET /api/vehicules`, `GET /api/vehicules/disponibles`, `PATCH /api/vehicules/{id}/statut?statut=...`, `PATCH /api/vehicules/{id}/kilometrage?kilometrage=...`. |
| **Queues RabbitMQ partagées** | `"vehicule.queue"` (Achref), `"vehicule.immobilise"` (Farah -> écoutée par Achref), `"location.terminee"` (Nouha -> écoutée par Farah format `"<vehiculeId>:<kmRetour>"` et par Achref), `"notification.user"` (Farah -> `notification-user`), `"paiementQueue"` (Malek -> `paiement-consumer-test`). |
| **Variables d'env obligatoires (Docker & Multi-PC)** | `EUREKA_SERVER_URL`, `INSTANCE_IP` (ou `EUREKA_INSTANCE_IP`), `SPRING_RABBITMQ_HOST`, `SPRING_DATASOURCE_URL` (si MySQL), plus `management.health.rabbit.enabled=false` en dev si RabbitMQ est optionnel au démarrage. |

---

## 1. Farah — Branche `maintenance` (`Backend/maintenance-service :8086` + `Backend/notification-user`)

### Constat exact sur `origin/maintenance`
- **Points forts :** `pom.xml` déjà en `3.2.5` + `2023.0.1` + `springdoc 2.5.0` + `openfeign` + `resilience4j` + `amqp` + `actuator`. `@EnableDiscoveryClient` et `@EnableFeignClients` activés. `RabbitMQConfig`, `MaintenanceProducer` et `LocationConsumer` déjà en place.
- **Problèmes détectés à corriger :**
  1. **Fichiers/dossiers parasites sur la branche :** la racine contient un `pom.xml`, `src/`, `target/` et `.idea/`, et `Backend/` contient des doublons d'autres services (`api-gateway` sur `:8085`, `eureka-server`, `config-server`, `agence-service`, `paiement-service`, `reservation-service`, `utilisateur-service`, `vehicule-service`). Cela provoquera des conflits directs au merge avec la branche d'Achref.
  2. **Conflit de port critique sur `notification-user` :** `Backend/notification-user/src/main/resources/application.properties` utilise `server.port=8087`, qui est **le port officiel de `vehicule-service`** (Achref). Il faut passer `notification-user` sur un port libre (ex: `8088`).
  3. **Incompatibilité DTO sur `VehiculeClient` / `VehiculeDTO` :**
     - `VehiculeDTO` attend `(Long id, String marque, String modele, String immatriculation, Double valeurResiduelle)`, alors que `vehicule-service` renvoie `idVehicule` (et pas `id`, ni `valeurResiduelle`). Résultat : `id` sera `null` lors de la désérialisation JSON !
     - `VehiculeClient` n'a pas de classe `Fallback` + Resilience4j, et ni `VehiculeClient` ni `ReservationClient` ne sont encore injectés dans `ImmobilisationService` ou `InterventionService` pour de vrais appels inter-services.
  4. **Valeurs réseau en dur non Docker-ready :** `eureka.client.service-url.defaultZone`, `eureka.instance.ip-address` (`100.103.248.32`) et `spring.rabbitmq.host=localhost` sont codés en dur dans `maintenance-service` (et `localhost:8761` dans `notification-user`).

### Prompt IA prêt à copier-coller pour Farah

```text
Tu travailles sur la branche Git `maintenance` du projet microservices Spring Boot "DriveAway".
Architecture centrale déjà déployée par Achref (NE PAS recréer ni modifier) :
- Eureka Server central : port 8761 (`http://100.78.116.80:8761/eureka/` en Tailscale, ou `http://eureka-server:8761/eureka/` en Docker).
- API Gateway centrale : port 8080 (`http://100.78.116.80:8080`), qui route `/api/maintenance/**` vers `lb://MAINTENANCE-SERVICE` et expose le Swagger unifié via `/maintenance-service/v3/api-docs`.
- Service Véhicules (`VEHICULE-SERVICE`, port 8087) qui expose :
  - `GET /api/vehicules/{id}` -> JSON `VehiculeResponse` avec les champs exacts : `idVehicule` (Long), `immatriculation` (String), `marque` (String), `modele` (String), `annee` (Integer), `kilometrage` (Integer), `statut` (String), `images` (List<String>), `categorie` (objet). ATTENTION : l'ID s'appelle `idVehicule` (PAS `id`) et il n'y a PAS de champ `valeurResiduelle`.
  - `PATCH /api/vehicules/{id}/statut?statut=EN_MAINTENANCE` (ou `DISPONIBLE`).
- Queues RabbitMQ partagées dans l'équipe : `"vehicule.immobilise"`, `"location.terminee"`, `"notification.user"`.

Voici exactement ce que tu dois nettoyer, corriger et tester sur ma branche `maintenance`, étape par étape, sans toucher aux autres branches :

1. NETTOYAGE STRICT DE LA BRANCHE (éviter tout conflit de merge) :
   - Supprime à la racine du dépôt les fichiers orphelins `pom.xml`, `src/`, `target/` (vérifie qu'ils ne sont plus suivis par Git et assure-toi que `target/` et `.idea/` sont ignorés dans `.gitignore`).
   - Dans `Backend/`, ne garde QUE `Backend/maintenance-service` et `Backend/notification-user`. Supprime les dossiers doublons/vides ou copies locales des autres services (`Backend/api-gateway`, `Backend/eureka-server`, `Backend/config-server`, `Backend/agence-service`, `Backend/paiement-service`, `Backend/reservation-service`, `Backend/utilisateur-service`, `Backend/vehicule-service`).

2. FIX DU CONFLIT DE PORT SUR `Backend/notification-user` :
   - Le port `8087` est réservé à `vehicule-service` (Achref). Change `server.port=8088` dans `Backend/notification-user/src/main/resources/application.properties`.
   - Paramètre les URLs via variables d'environnement pour supporter local + Tailscale + Docker :
     - `spring.rabbitmq.host=${SPRING_RABBITMQ_HOST:localhost}`
     - `spring.rabbitmq.port=${SPRING_RABBITMQ_PORT:5672}`
     - `spring.rabbitmq.username=${SPRING_RABBITMQ_USER:guest}`
     - `spring.rabbitmq.password=${SPRING_RABBITMQ_PASSWORD:guest}`
     - `eureka.client.service-url.defaultZone=${EUREKA_SERVER_URL:http://100.78.116.80:8761/eureka/}`
     - `eureka.instance.ip-address=${INSTANCE_IP:100.103.248.32}`
     - `eureka.instance.instance-id=${spring.application.name}:${eureka.instance.ip-address}:${server.port}`
     - `management.health.rabbit.enabled=false` (pour ne pas passer `DOWN` dans Eureka si RabbitMQ est arrêté en dev).
     - Vérifie aussi `spring.cloud.inetutils.ignored-interfaces` (`VMnet.*`, `VMware.*`, `vEthernet.*`) et `preferred-networks=100.` pour Tailscale.

3. PARAMÉTRAGE DYNAMIQUE & PROPRETÉ DE `Backend/maintenance-service/src/main/resources/application.properties` :
   - Remplace les valeurs en dur par des variables d'environnement avec fallback :
     - `eureka.client.service-url.defaultZone=${EUREKA_SERVER_URL:http://100.78.116.80:8761/eureka/}`
     - `eureka.instance.ip-address=${INSTANCE_IP:100.103.248.32}`
     - `eureka.instance.instance-id=${spring.application.name}:${eureka.instance.ip-address}:${server.port}`
     - `spring.rabbitmq.host=${SPRING_RABBITMQ_HOST:localhost}`
     - `spring.rabbitmq.port=${SPRING_RABBITMQ_PORT:5672}`
     - `spring.rabbitmq.username=${SPRING_RABBITMQ_USER:guest}`
     - `spring.rabbitmq.password=${SPRING_RABBITMQ_PASSWORD:guest}`
   - Ajoute `spring.cloud.inetutils.ignored-interfaces=VMnet.*,VMware.*,vEthernet.*` et `spring.cloud.inetutils.preferred-networks=100.` (pour ne jamais annoncer une IP VMware dans Eureka).
   - Vérifie `management.endpoints.web.exposure.include=health,info,metrics` (ou garde `loggers` uniquement si demandé dans ton atelier Actuator), tout en gardant `management.health.rabbit.enabled=false`.
   - Vérifie le `OpenApiConfig` pour que Swagger fonctionne aussi quand on passe par l'API Gateway (`http://localhost:8080/maintenance-service/v3/api-docs` sans imposer un serveur `localhost:8086` qui bloquerait "Try it out" depuis un autre PC ; préfère une URL relative `/` ou laisse SpringDoc inférer le host).

4. CORRECTION DU CONTRAT OPENFEIGN (`VehiculeDTO`, `VehiculeClient` + FALLBACK + USAGE RÉEL) :
   - Corrige `com.driveaway.maintenance_service.dto.VehiculeDTO` pour matcher exactement la réponse de `vehicule-service` :
     - Ajoute `@JsonIgnoreProperties(ignoreUnknown = true)`.
     - Utilise `@JsonProperty("idVehicule") Long idVehicule` (ou garde `id` annoté `@JsonAlias("idVehicule")`, le mieux étant `Long idVehicule` ou les deux compatibles), `String marque`, `String modele`, `String immatriculation`, `Integer kilometrage`, `String statut` (rend `valeurResiduelle` optionnel/nullable car `vehicule-service` ne le renvoie pas).
   - Ajoute `VehiculeClientFallback` (`@Component`) pour `VehiculeClient` avec configuration Resilience4j (`resilience4j.circuitbreaker.instances.vehicule-service.*`), exactement comme tu l'as fait pour `ReservationClientFallback`.
   - Branche réellement `VehiculeClient` et `ReservationClient` dans la logique métier :
     - Dans `ImmobilisationService.creer(...)` : appelle `vehiculeClient.getVehiculeById(vehiculeId)` (vérification avec gestion propre si mode dégradé/404) et `reservationClient.verifierConflit(vehiculeId)` (avec log/alerte si conflit détecté, sans planter si `reservation-service` est down grâce au fallback !). Optionnel mais super propre : appelle `vehiculeClient` ou envoie bien l'événement `"vehicule.immobilise"` (que `VehiculeConsumer` d'Achref écoute déjà !).
     - Dans `InterventionService` : vérifie l'existence du véhicule via `VehiculeClient` lors de la création d'intervention si disponible.
   - Vérifie aussi `LocationConsumer` : sécurise le parsing du message `"<vehiculeId>:<kmRetour>"` (try/catch `NumberFormatException` pour qu'un message mal formé ne boucle pas en erreur infinie dans RabbitMQ).

5. VÉRIFICATION & TESTS :
   - Lance `mvn clean test` et `mvn spring-boot:run` dans `Backend/maintenance-service` ET `Backend/notification-user`.
   - Vérifie `/actuator/health`, `/actuator/info`, `/v3/api-docs` et l'enregistrement dans Eureka (si accessible) sans erreur ni conflit de port avec `8087`.
   - Donne-moi un résumé clair des fichiers supprimés, modifiés et des résultats des tests.
```

---

## 2. Malek — Branche `facturation` (`facturation-service :8083` + `paiement-consumer-test`)

### Constat exact sur `origin/facturation`
- **Points forts :** Spring Boot `3.2.5`, Spring Cloud `2023.0.1`, Eureka client bien configuré (`healthcheck.enabled: true`, `EUREKA_SERVER_URL`, `EUREKA_INSTANCE_IP`), Actuator (`health,info,metrics`, `info.app.*`), RabbitMQ avec `PaiementProducer` (`paiementQueue`) et `paiement-consumer-test`, `management.health.rabbit.enabled: false`.
- **Problèmes détectés à corriger :**
  1. **Structure du repo non alignée + doublons Eureka/Gateway :** Les modules sont à la racine (`api-gateway/`, `eureka-server/`, `facturation-service/`, `paiement-consumer-test/`, `pom.xml`, `Lancer-Facturation.cmd`, `"DriveAway — Atelier RabbitMQ"`) au lieu d'être dans `Backend/`. Les dossiers `api-gateway/` et `eureka-server/` sur sa branche dupliquent ceux d'Achref.
  2. **Swagger / OpenAPI absent (`springdoc-openapi-starter-webmvc-ui` manquant) :** L'API Gateway centrale (`:8080/swagger-ui.html`) tente de charger `/facturation-service/v3/api-docs`, qui renvoie actuellement 404 faute de dépendance `springdoc`.
  3. **Bug identifié sur `test-facturation.html` (`crypto.randomUUID()` + conflit `/api/vehicules`) :**
     - **Cause racine exacte du blocage sur `"Connexion à l’API..."` :** dans `facturation-service/src/main/resources/static/test-facturation.html`, la fonction `newReference()` appelle `crypto.randomUUID()` dès le chargement de la page (avant même l'appel API des véhicules et des statistiques). Or `crypto.randomUUID()` n'existe que sur HTTPS ou `localhost` ! Dès que la page est ouverte via une IP Tailscale en HTTP (`http://100.92.208.91:8083/test-facturation.html` ou `http://100.78.116.80:8080/...`), Chrome bloque `crypto.randomUUID()` (`TypeError: crypto.randomUUID is not a function`), ce qui stoppe tout le `<script>` avant le chargement des véhicules, des statistiques, des factures et des boutons !
     - **Second problème sur `/api/vehicules` :** `BillingController` (`@RequestMapping("/api")`) expose `@GetMapping("/vehicules")` avec une liste codée en dur (`BillingService.VEHICLES`). Côté Gateway (`:8080`), `/api/vehicules/**` est routé vers Achref (`VEHICULE-SERVICE`), pas vers `facturation-service` (et les champs diffèrent : `idVehicule` vs `id`, pas de champ `prix`).
  4. **`@EnableDiscoveryClient` absent** sur `tn.driveaway.DriveAway` (bon à expliciter), RabbitMQ `host: localhost` codé en dur dans `application.yml`, pas de communication OpenFeign vers `VEHICULE-SERVICE` ou `RESERVATION-SERVICE`, et aucun test unitaire dans `facturation-service`.

### Prompt IA prêt à copier-coller pour Malek

```text
Tu travailles sur la branche Git `facturation` du projet microservices Spring Boot "DriveAway".
Architecture centrale déjà déployée par Achref (NE PAS recréer ni dupliquer) :
- Eureka Server central : port 8761 (`http://100.78.116.80:8761/eureka/` en Tailscale, ou `http://eureka-server:8761/eureka/` en Docker).
- API Gateway centrale : port 8080 (`http://100.78.116.80:8080`), qui route déjà :
  `/api/factures/**, /api/paiements/**, /api/cautions/**, /api/stripe/webhook, /factures/**, /paiements/**` -> `lb://FACTURATION-SERVICE`
  et expose le Swagger unifié sur `http://localhost:8080/swagger-ui.html` en appelant `/facturation-service/v3/api-docs`.
- Service Véhicules (`VEHICULE-SERVICE`, port 8087) : expose `GET /api/vehicules` (renvoie une liste JSON avec `idVehicule`, `marque`, `modele`, `immatriculation`, `statut`, `categorie`) et `GET /api/vehicules/{id}`.
- ATTENTION : `/api/vehicules/**` sur la Gateway appartient à `VEHICULE-SERVICE` (Achref), PAS à `facturation-service` !

Voici tout ce que tu dois corriger, nettoyer et compléter sur ma branche `facturation` :

1. RANGEMENT & NETTOYAGE POUR LE MERGE MULTI-ÉQUIPE :
   - Déplace/organise mes modules microservices sous `Backend/facturation-service` et `Backend/paiement-consumer-test` pour matcher la convention du projet (`Backend/<service>`).
   - Supprime les doublons locaux `eureka-server/` et `api-gateway/` (Achref gère déjà l'Eureka Server `:8761` et l'API Gateway `:8080` centraux sur `main` ; ne garde pas de Gateway/Eureka concurrents dans ma branche finale). Adapte `pom.xml` et `Lancer-Facturation.cmd` en conséquence (ou supprime les fichiers temporaires inutiles comme `"DriveAway — Atelier RabbitMQ"` si c'est une note temporaire).

2. AJOUT D'OPENAPI / SWAGGER POUR LE PORTAIL UNIFIÉ DE LA GATEWAY :
   - Ajoute la dépendance suivante dans `facturation-service/pom.xml` :
     ```xml
     <dependency>
         <groupId>org.springdoc</groupId>
         <artifactId>springdoc-openapi-starter-webmvc-ui</artifactId>
         <version>2.5.0</version>
     </dependency>
     ```
   - Vérifie que `GET /v3/api-docs` et `GET /swagger-ui.html` répondent bien (`200 OK`) afin que la Gateway centrale `:8080/swagger-ui.html` puisse afficher les endpoints de `facturation-service`.

3. CORRECTION DU BUG SUR `test-facturation.html` (`crypto.randomUUID()` + CONFLIT `/api/vehicules`) :
   - Corrige le bug critique dans `facturation-service/src/main/resources/static/test-facturation.html` :
     - La fonction `newReference()` appelle `crypto.randomUUID()` au chargement de la page, avant l'appel `run('Catalogue véhicules', ...)`. Sur une IP distante en HTTP (`http://100.92.208.91:8083/...` ou `http://100.78.116.80:8080/...`), `crypto.randomUUID` est `undefined` (navigateur non-HTTPS hors `localhost`) et fait planter tout le script JavaScript : la page reste figée sur `"Connexion à l'API…"`, les statistiques affichent `—`, les listes `Véhicule` restent vides et les boutons ne réagissent pas.
     - Remplace `crypto.randomUUID()` par un générateur UUID v4 avec fallback via `crypto.getRandomValues` (qui fonctionne partout, même en HTTP sur Tailscale) :
       ```js
       function generateUuid() {
         if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
           return crypto.randomUUID();
         }
         const bytes = crypto.getRandomValues(new Uint8Array(16));
         bytes[6] = (bytes[6] & 0x0f) | 0x40;
         bytes[8] = (bytes[8] & 0x3f) | 0x80;
         const hex = Array.from(bytes, b => b.toString(16).padStart(2, '0')).join('');
         return `${hex.slice(0,8)}-${hex.slice(8,12)}-${hex.slice(12,16)}-${hex.slice(16,20)}-${hex.slice(20)}`;
       }
       ```
     - Ajoute aussi une gestion d'erreur visible (`try/catch` / message rouge) et utilise des chemins qui fonctionnent à la fois en accès direct (`:8083/test-facturation.html`) ET via la Gateway (`:8080/facturation-service/test-facturation.html`, en calculant le préfixe base automatiquement si l'URL commence par `/facturation-service`).
   - Dans `BillingController`, change ou duplique l'endpoint catalogue vers `/api/factures/vehicules` (car `/api/vehicules` sur la Gateway `:8080` route vers `VEHICULE-SERVICE` d'Achref qui ne retourne pas `id`/`prix`), et mets à jour `test-facturation.html` pour appeler `/factures/vehicules`.

4. COMMUNICATION INTER-MICROSERVICES (OpenFeign + Resilience4j vers `VEHICULE-SERVICE`) :
   - Ajoute `@EnableDiscoveryClient` et `@EnableFeignClients` sur `tn.driveaway.DriveAway`.
   - Ajoute `spring-cloud-starter-openfeign` et `spring-cloud-starter-circuitbreaker-resilience4j` dans `facturation-service/pom.xml`.
   - Crée un client Feign `VehiculeClient` (`@FeignClient(name = "vehicule-service", path = "/api/vehicules", fallback = VehiculeClientFallback.class)`) pour récupérer la liste réelle des véhicules (`GET /api/vehicules`) depuis le microservice d'Achref (`idVehicule`, `marque`, `modele`, `immatriculation`), avec un **fallback** sur la liste locale `VEHICLES` si `vehicule-service` est éteint !
   - Optionnel mais recommandé : ajoute aussi un consumer RabbitMQ (ou vérifie `PaiementProducer`) documenté pour le scénario inter-services.

5. CONFIGURATION DYNAMIQUE DOCKER & MULTI-PC (`application.yml` & `BillingDataSource`) :
   - Dans `application.yml`, rends RabbitMQ et Eureka 100% configurables par variables d'environnement :
     - `spring.rabbitmq.host: ${SPRING_RABBITMQ_HOST:localhost}`
     - `spring.rabbitmq.port: ${SPRING_RABBITMQ_PORT:5672}`
     - `spring.rabbitmq.username: ${SPRING_RABBITMQ_USER:guest}`
     - `spring.rabbitmq.password: ${SPRING_RABBITMQ_PASSWORD:guest}`
     - Ajoute `spring.cloud.inetutils.ignored-interfaces: ['VMnet.*', 'VMware.*', 'vEthernet.*']` et `preferred-networks: ['100\.']` pour éviter que Tailscale/Eureka prennent une carte virtuelle VMware.
   - Vérifie `BillingDataSource.java` : assure-toi que l'URL JDBC, l'utilisateur et le mot de passe MySQL utilisent des variables d'environnement (`SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD` ou équivalent) avec fallback propre pour que ça tourne autant en local XAMPP qu'en conteneur Docker MySQL.

6. TESTS :
   - Ajoute au moins un test JUnit (`@SpringBootTest` avec H2 en profil test ou mock) dans `facturation-service/src/test`.
   - Lance `mvn test` sur `facturation-service` et `paiement-consumer-test` et vérifie que tout compile et passe, puis résume-moi tout ce que tu as corrigé.
```

---

## 3. Nouha — Branche `reservation-service` (`Backend/reservation-service :8082`)

### Constat exact sur `origin/reservation-service`
- **Points forts :** Dossier déjà bien rangé dans `Backend/reservation-service/`. Spring Boot `3.2.5` + Spring Cloud `2023.0.1`, `@EnableDiscoveryClient`, port `8082`, `EUREKA_SERVER_URL` et `INSTANCE_IP` déjà paramétrés dans `application.yml`, `healthcheck.enabled: true`, `info.app.*`, `@RequestMapping("/api/reservations")` cohérent avec la Gateway, contrats + PDF + calcul de pénalités déjà développés.
- **Problèmes détectés à corriger :**
  1. **Swagger / OpenAPI absent :** `springdoc-openapi-starter-webmvc-ui` `2.5.0` manque dans `pom.xml` -> `/reservation-service/v3/api-docs` renvoie 404 dans le Swagger unifié de la Gateway.
  2. **Aucune communication inter-services (ni OpenFeign, ni RabbitMQ) :**
     - `maintenance-service` (Farah) attend un endpoint `GET /api/reservations/conflits?vehiculeId={vehiculeId}` retournant `ReservationConflitDTO(Long reservationId, Long vehiculeId, boolean enConflit, String message)`, qui n'existe pas encore dans `ReservationController` !
     - `vehicule-service` (`VehiculeConsumer`) et `maintenance-service` (`LocationConsumer`) écoutent déjà la queue RabbitMQ `"location.terminee"` au format `"<vehiculeId>:<kilometrageRetour>"`, mais `ContratService.enregistrerRetour(...)` n'envoie encore aucun événement RabbitMQ !
     - Lors d'une réservation (`POST /api/reservations`), `reservation-service` ne vérifie pas encore via OpenFeign l'existence/disponibilité du véhicule (`VEHICULE-SERVICE`), du client (`UTILISATEUR-SERVICE`) et de l'agence (`AGENCE-SERVICE`).
  3. **URL MySQL en dur :** `jdbc:mysql://localhost:3307/reservation_db...` est codée en dur dans `application.yml` (bloquant en Docker ou sur un MySQL port `3306`).

### Prompt IA prêt à copier-coller pour Nouha

```text
Tu travailles sur la branche Git `reservation-service` (`Backend/reservation-service`) du projet microservices Spring Boot "DriveAway".
Architecture centrale déjà déployée et vérifiée par l'équipe :
- Eureka Server (Achref) : `8761` (`http://100.78.116.80:8761/eureka/`).
- API Gateway (Achref) : `8080`, route `/api/reservations/**` -> `lb://RESERVATION-SERVICE`, et appelle `/reservation-service/v3/api-docs` pour le Swagger unifié.
- `vehicule-service` (`VEHICULE-SERVICE`, port `8087`) :
  - `GET /api/vehicules/{id}` -> JSON avec `idVehicule` (Long), `immatriculation`, `marque`, `modele`, `kilometrage` (Integer), `statut` (String : `"DISPONIBLE"`, `"LOUE"`, `"EN_MAINTENANCE"`, etc.).
  - `PATCH /api/vehicules/{id}/statut?statut=...`
  - `PATCH /api/vehicules/{id}/kilometrage?kilometrage=...`
  - Écoute la queue RabbitMQ `"location.terminee"`.
- `maintenance-service` (`MAINTENANCE-SERVICE`, port `8086`) :
  - Appelle déjà en OpenFeign `GET /api/reservations/conflits?vehiculeId={vehiculeId}` et attend un JSON :
    `{ "reservationId": Long (nullable), "vehiculeId": Long, "enConflit": boolean, "message": String }`.
  - Écoute déjà la queue RabbitMQ `"location.terminee"` et attend EXACTEMENT le format String `"<vehiculeId>:<kilometrageRetour>"` (exemple : `"1:10200"`).
- `utilisateur-service` (`UTILISATEUR-SERVICE`, port `8081`) : `GET /api/users/{id}`.
- `agence-service` (`AGENCE-SERVICE`, port `8085`) : `GET /api/agences/{id}` et `GET /api/agences/{id}/ouverture`.

Voici ce que tu dois ajouter et corriger dans `Backend/reservation-service` :

1. AJOUTER OPENAPI / SWAGGER (`pom.xml`) :
   - Ajoute `springdoc-openapi-starter-webmvc-ui` version `2.5.0` dans `Backend/reservation-service/pom.xml` pour activer `/v3/api-docs` et `/swagger-ui.html` (requis par l'API Gateway centrale `:8080/swagger-ui.html`).

2. AJOUTER RABBITMQ ET PUBLIER `"location.terminee"` AU RETOUR DU VÉHICULE :
   - Ajoute `spring-boot-starter-amqp` dans `pom.xml`.
   - Crée `RabbitMQConfig` déclarant la queue durable `public static final String LOCATION_TERMINEE_QUEUE = "location.terminee";` (`new Queue(LOCATION_TERMINEE_QUEUE, true)`).
   - Crée un `ReservationProducer` qui envoie sur `"location.terminee"` le message texte exact `vehiculeId + ":" + kilometrageRetour` (car `LocationConsumer` de Farah fait `message.split(":")` pour extraire `vehiculeId` et `kmRetour`, et `VehiculeConsumer` d'Achref le reçoit également).
   - Appelle ce producer dans `ContratService.enregistrerRetour(Long id, RetourRequest req)` juste après la sauvegarde du retour (ou via `TransactionSynchronization` après commit) !
   - Dans `application.yml`, ajoute :
     ```yaml
     spring:
       rabbitmq:
         host: ${SPRING_RABBITMQ_HOST:localhost}
         port: ${SPRING_RABBITMQ_PORT:5672}
         username: ${SPRING_RABBITMQ_USER:guest}
         password: ${SPRING_RABBITMQ_PASSWORD:guest}
     management:
       health:
         rabbit:
           enabled: false
     ```
     (`management.health.rabbit.enabled: false` est important pour qu'Eureka garde le service `UP` même si un développeur n'a pas lancé RabbitMQ localement).

3. AJOUTER L'ENDPOINT ATTENDU PAR `maintenance-service` (`GET /api/reservations/conflits`) :
   - Dans `ReservationController`, ajoute :
     `@GetMapping("/conflits")` prenant `@RequestParam("vehiculeId") Long vehiculeId`.
   - Crée un DTO `ReservationConflitResponse(Long reservationId, Long vehiculeId, boolean enConflit, String message)` qui vérifie en base s'il existe une réservation active/confirmée/en cours pour ce `vehiculeId` à partir d'aujourd'hui.
   - Ainsi, le `ReservationClient` OpenFeign de Farah cessera de tomber en fallback et obtiendra la vraie réponse métier !

4. AJOUTER OPENFEIGN + RESILIENCE4J (APPELS VERS VEHICULE / USER / AGENCE) :
   - Ajoute `spring-cloud-starter-openfeign` et `spring-cloud-starter-circuitbreaker-resilience4j` dans `pom.xml`, et `@EnableFeignClients` sur `ReservationServiceApplication`.
   - Crée des clients Feign avec fallback Resilience4j (mode dégradé propre si un service ami est arrêté en test unitaire) :
     - `VehiculeClient` (`name = "vehicule-service"`, `path = "/api/vehicules"`) avec `@JsonProperty("idVehicule") Long idVehicule` dans son DTO pour vérifier le véhicule à la création de réservation et mettre à jour son statut/kilométrage au départ et au retour (ou via fallback si indisponible).
     - Optionnel mais recommandé : `UserClient` (`name = "utilisateur-service"`, `path = "/api/users"`) et `AgenceClient` (`name = "agence-service"`, `path = "/api/agences"`) avec fallbacks.

5. RENDRE MYSQL & EUREKA DYNAMIQUES POUR DOCKER (`application.yml`) :
   - Remplace la datasource en dur par :
     ```yaml
     spring:
       datasource:
         url: ${SPRING_DATASOURCE_URL:jdbc:mysql://localhost:3307/reservation_db?createDatabaseIfNotExist=true&useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC}
         username: ${SPRING_DATASOURCE_USERNAME:root}
         password: ${SPRING_DATASOURCE_PASSWORD:}
     ```
   - Ajoute aussi sous `spring.cloud.inetutils` :
     `ignored-interfaces: ['VMnet.*', 'VMware.*', 'vEthernet.*']` et `preferred-networks: ['100\.']`, ainsi que `lease-renewal-interval-in-seconds: 10` et `lease-expiration-duration-in-seconds: 30` sous `eureka.instance`.

6. VÉRIFICATION :
   - Vérifie `mvn clean test` (ajoute un test de contexte/contrôleur si nécessaire avec profil H2 pour les tests automatisés afin que `mvn test` passe même sans MySQL lancé !).
   - Teste `GET /v3/api-docs`, `GET /actuator/health`, `GET /api/reservations/conflits?vehiculeId=1` et le flux `PATCH /api/reservations/contrats/{id}/retour`.
```

---

## 4. Wissal — Branche `user` (`Backend/utilisateur-service :8081`)

### Constat exact sur `origin/user`
- **Points forts :** Structure déjà propre sous `Backend/utilisateur-service/`, Spring Boot `3.2.5`, Spring Cloud `2023.0.1`, `@EnableDiscoveryClient`, `spring.application.name=utilisateur-service`, `server.port=8081`, Eureka Tailscale configuré (`100.78.116.80:8761`, `100.105.212.117`).
- **Problèmes détectés à corriger :**
  1. **Configuration Actuator & Eureka incomplète dans `application.properties` :**
     - `management.endpoints.web.exposure.include=health,info,metrics` est absent -> `/actuator/health` et `/actuator/info` ne sont pas pleinement exposés.
     - `eureka.client.healthcheck.enabled=true` et `info.app.*` sont absents.
     - `100.78.116.80` et `100.105.212.117` sont codés en dur sans variables d'environnement (`EUREKA_SERVER_URL`, `INSTANCE_IP`).
  2. **Swagger / OpenAPI absent :** `springdoc-openapi-starter-webmvc-ui` `2.5.0` manque dans `pom.xml` -> `/utilisateur-service/v3/api-docs` est inaccessible depuis le Swagger unifié de la Gateway (`:8080/swagger-ui.html`).
  3. **Validation absente + `@CrossOrigin("*")` sur les contrôleurs :**
     - `spring-boot-starter-validation` manque dans `pom.xml` (pas de `@Email` / `@NotBlank` / `@Valid`).
     - `@CrossOrigin("*")` sur `UserController` et `ProfilController` peut créer un conflit CORS avec la Gateway qui active `allowCredentials: true` (les navigateurs refusent `Access-Control-Allow-Origin: *` combiné à `Access-Control-Allow-Credentials: true`).
  4. **Aucune intégration asynchrone RabbitMQ :** peut consommer la queue `"notification.user"` (déclarée par Farah) ou publier un événement utilisateur pour compléter les ateliers RabbitMQ.

### Prompt IA prêt à copier-coller pour Wissal

```text
Tu travailles sur la branche Git `user` (`Backend/utilisateur-service`) du projet microservices Spring Boot "DriveAway".
Architecture centrale déjà déployée par Achref :
- Eureka Server (Achref) : port `8761` (`http://100.78.116.80:8761/eureka/`).
- API Gateway (Achref) : port `8080`, qui route `/api/utilisateurs/**, /api/users/**, /api/profils/**, /api/auth/**` -> `lb://UTILISATEUR-SERVICE`, gère déjà le CORS globalement (`DedupeResponseHeader` + `allowCredentials: true`), et appelle `/utilisateur-service/v3/api-docs` pour le Swagger unifié sur `http://localhost:8080/swagger-ui.html`.

Voici exactement ce que tu dois ajouter et corriger dans `Backend/utilisateur-service` :

1. DÉPENDANCES MANQUANTES DANS `Backend/utilisateur-service/pom.xml` :
   - Ajoute `springdoc-openapi-starter-webmvc-ui` version `2.5.0` (indispensable pour que l'API Gateway affiche ton microservice dans `/swagger-ui.html`).
   - Ajoute `spring-boot-starter-validation` pour valider les entrées (`@NotBlank`, `@Email`, `@Valid` dans `UserController` et `ProfilController`).
   - Ajoute `spring-boot-starter-amqp` si tu veux connecter RabbitMQ (voir point 4 ci-dessous).

2. COMPLÉTER `application.properties` (EUREKA, ACTUATOR, ENV VARS & TAILSCALE) :
   Mets à jour `Backend/utilisateur-service/src/main/resources/application.properties` avec :
   - Variables d'environnement dynamiques pour Eureka (compatibles local, Tailscale et Docker) :
     ```properties
     eureka.client.service-url.defaultZone=${EUREKA_SERVER_URL:http://100.78.116.80:8761/eureka/}
     eureka.client.enabled=true
     eureka.client.register-with-eureka=true
     eureka.client.fetch-registry=true
     eureka.client.healthcheck.enabled=true

     eureka.instance.prefer-ip-address=true
     eureka.instance.ip-address=${INSTANCE_IP:100.105.212.117}
     eureka.instance.instance-id=${spring.application.name}:${eureka.instance.ip-address}:${server.port}
     eureka.instance.lease-renewal-interval-in-seconds=10
     eureka.instance.lease-expiration-duration-in-seconds=30

     spring.cloud.inetutils.ignored-interfaces=VMnet.*,VMware.*,vEthernet.*
     spring.cloud.inetutils.preferred-networks=100.
     ```
   - Exposition Actuator + métadonnées `info.app.*` pour le dashboard Eureka :
     ```properties
     management.endpoints.web.exposure.include=health,info,metrics
     management.endpoint.health.show-details=always
     management.info.env.enabled=true
     management.health.rabbit.enabled=false

     info.app.name=utilisateur-service
     info.app.version=1.0.0
     info.app.description=Microservice DriveAway - Gestion Utilisateurs et Profils
     info.app.developer=Wissal
     ```

3. NETTOYER `@CrossOrigin("*")` POUR ÉVITER LES CONFLITS CORS GATEWAY :
   - Retire `@CrossOrigin("*")` de `UserController` et `ProfilController` (ou remplace par une config CORS conditionnelle désactivée par défaut via `app.cors.enabled=${APP_CORS_ENABLED:false}` sans `*` + credentials), car l'API Gateway `:8080` gère déjà les en-têtes CORS et bloque/avertit quand `*` entre en conflit avec `allowCredentials: true`.

4. VALIDATION, ENDPOINTS DE VÉRIFICATION & RABBITMQ (RECOMMANDÉ) :
   - Ajoute des validations sur `User` / DTOs (`@NotBlank` sur `nom`, `prenom`, `@Email @NotBlank` sur `email`) et un `GlobalExceptionHandler` retournant des statuts HTTP propres (`404` si introuvable, `409` si email déjà existant, `400` si validation échoue).
   - Assure-toi que `GET /api/users/{id}` et `GET /api/profils/{id}/permis-valide` renvoient un format JSON clair utilisable par `reservation-service`.
   - Ajoute un listener/config RabbitMQ simple (`spring-boot-starter-amqp` + `spring.rabbitmq.host=${SPRING_RABBITMQ_HOST:localhost}`) écoutant ou déclarant `"notification.user"` (ou `"user.events"`) avec `management.health.rabbit.enabled=false` pour qu'aucun démarrage ne plante si RabbitMQ est arrêté.

5. PRÉPARATION KEYCLOAK (NE PAS ACTIVER LE BLOCAGE POUR L'INSTANT) :
   - Ajoute simplement un champ optionnel `private String keycloakId;` (et éventuellement `private String role;` par défaut `"CLIENT"`) sur l'entité `User`, sans ajouter `spring-boot-starter-security` bloquant tant que toute l'équipe n'active pas Keycloak sur la Gateway.

6. TESTS & VÉRIFICATION :
   - Lance `mvn clean test` et vérifie que le test `UserServiceApplicationTests` passe.
   - Démarre le service et vérifie `GET http://localhost:8081/actuator/health`, `GET http://localhost:8081/actuator/info` et `GET http://localhost:8081/v3/api-docs`.
```

---

## 5. Mahmoud — Branche `agence-service` (`Backend/agence-service :8085`)

### Constat exact sur `origin/agence-service`
- **Points forts :** Le microservice `Backend/agence-service` est déjà quasiment exemplaire : Spring Boot `3.2.5`, Spring Cloud `2023.0.1`, `springdoc 2.5.0`, `actuator` complet (`health,info,metrics`, probes k8s, `info.app.*`), `CorsConfig` proprement désactivable (`APP_CORS_ENABLED:false`), `problemdetails` activé, `EUREKA_SERVER_URL` déjà paramétrable, et des endpoints métier très riches (`/api/agences/{id}/ouverture`, `/retour-autorise`, `/proximite`, `/points`).
- **Problèmes détectés à corriger :**
  1. **DOUBLONS CRITIQUES DANS LA BRANCHE :** `origin/agence-service` contient `Backend/api-gateway/` et `Backend/eureka-server/` ! Au moment du merge avec la branche d'Achref, cela provoquerait des conflits directs sur l'API Gateway et Eureka.
  2. **Sélection d'IP Tailscale vs VMware (`inetutils`) & Docker env vars :** `prefer-ip-address: true` est activé sans `ignored-interfaces` (`VMnet.*`, `VMware.*`, `vEthernet.*`) ni `INSTANCE_IP`, ce qui risque sur Windows d'enregistrer une IP VMware locale dans Eureka au lieu de l'IP Tailscale `100.x`.
  3. **Inter-communication (optionnel / intégration finale) :** Pour l'instant `agence-service` n'a ni `openfeign` ni `amqp` (ce qui est normal s'il agit uniquement en fournisseur REST pour `reservation-service`), mais l'ajout d'un `VehiculeClient` (ou d'un test/event RabbitMQ léger si demandé par l'atelier) ou au minimum de tests JUnit d'intégration validera l'ensemble.

### Prompt IA prêt à copier-coller pour Mahmoud

```text
Tu travailles sur la branche Git `agence-service` (`Backend/agence-service`) du projet microservices Spring Boot "DriveAway".
Ton microservice `agence-service` (port `8085`) est déjà très propre (Spring Boot 3.2.5, Spring Cloud 2023.0.1, springdoc 2.5.0, Actuator, CorsConfig désactivé pour la Gateway, RFC 9457 ProblemDetails).

Voici les quelques nettoyages et ajustements précis nécessaires pour le rendre 100% compatible avec l'intégration centrale d'Achref (Eureka `:8761` + API Gateway `:8080` + Docker) :

1. SUPPRESSION DES DOUBLONS GATEWAY & EUREKA (TRÈS IMPORTANT AVANT MERGE) :
   - Sur cette branche, `Backend/api-gateway` et `Backend/eureka-server` ont été commis en double alors qu'Achref maintient les versions officielles centrales dans sa branche.
   - Supprime `Backend/api-gateway` et `Backend/eureka-server` de ma branche `agence-service` pour ne conserver uniquement que `Backend/agence-service` (et sa documentation dédiée) et garantir un merge 100% sans conflit sur `main`.

2. FIABILISER LA DÉCOUVERTE EUREKA SUR TAILSCALE & DOCKER (`Backend/agence-service/src/main/resources/application.yml`) :
   - Ajoute la configuration `inetutils` sous `spring.cloud` pour empêcher Windows/VMware d'envoyer une mauvaise IP virtuelle à Eureka :
     ```yaml
     spring:
       cloud:
         inetutils:
           ignored-interfaces:
             - 'VMnet.*'
             - 'VMware.*'
             - 'vEthernet.*'
           preferred-networks:
             - '100\.'
     ```
   - Sous `eureka.instance`, ajoute `ip-address` et `instance-id` paramétrables (avec fallback propre si `INSTANCE_IP` n'est pas fourni, ou laisse Spring choisir l'IP non-VMware) :
     - Garde `defaultZone: ${EUREKA_SERVER_URL:http://100.78.116.80:8761/eureka/}` (ou `http://localhost:8761/eureka/` si tu préfères en local, mais explique clairement dans le README comment passer `EUREKA_SERVER_URL=http://100.78.116.80:8761/eureka/` pour rejoindre l'Eureka d'Achref sur Tailscale).

3. VÉRIFICATION DU CONTRAT AVEC LA GATEWAY & RESERVATION-SERVICE :
   - Vérifie que tous les contrôleurs (`AgenceController` et `PointRetraitController`) restent bien sous `/api/agences/**` (car la Gateway d'Achref route `/api/agences/**` vers `lb://AGENCE-SERVICE`).
   - Vérifie que `/v3/api-docs` fonctionne et ne force pas un serveur absolu qui casserait `http://localhost:8080/swagger-ui.html` (portail Swagger unifié de la Gateway).
   - Vérifie que `GET /api/agences/{id}`, `GET /api/agences/{id}/ouverture` et `GET /api/agences/{id}/retour-autorise` répondent bien avec des codes HTTP propres (`200` / `404`) pour être appelés par `reservation-service` via OpenFeign.

4. (OPTIONNEL SELON BESOIN MÉTIER) TESTS & COMMUNICATION :
   - Si tu veux vérifier les appels sortants ou événements : vérifie tes tests unitaires/d'intégration existants dans `Backend/agence-service/src/test`, assure-toi que `mvn clean test` passe à 100% avec 0 erreur.
   - Si votre atelier exige que chaque service participe aussi à RabbitMQ ou OpenFeign côté sortant, tu peux ajouter un client OpenFeign léger `VehiculeClient` (avec Resilience4j fallback) ou laisser `agence-service` en service fournisseur central et me confirmer que `mvn test` passe intégralement.
```

---

## 6. Ce qu'il reste à faire pour finaliser 100% du projet DriveAway

Une fois que les 5 coéquipiers ont exécuté leur prompt et poussé leurs fixes sur leur branche respective :

1. **Intégration & Merge propre sur `main` (Achref + équipe) :**
   - Merger d'abord `eureka-server` / `api-gateway` / `gestion_vehicule_categorie` (Achref), puis `agence-service`, `maintenance`, `reservation-service`, `user`, `facturation`.
   - Vérifier qu'il n'existe qu'**un seul** `Backend/eureka-server` (`:8761`) et qu'**un seul** `Backend/api-gateway` (`:8080`).
2. **Test d'intégration global via `http://localhost:8080` :**
   - Tous les 6 microservices enregistrés `UP` dans Eureka (`8761`).
   - Tous les 6 Swaggers visibles dans la liste déroulante de `http://localhost:8080/swagger-ui.html`.
   - Scénarios inter-services bout-en-bout : Réservation (`8082`) -> Retour contrat -> RabbitMQ `"location.terminee"` -> `vehicule-service` (`8087`) + `maintenance-service` (`8086`) -> Vidange / Immobilisation -> RabbitMQ `"vehicule.immobilise"` -> `vehicule-service` + `notification-user` (`8088`).
3. **Keycloak (Dernière brique sécurité avant la soutenance) :**
   - Lancer un conteneur Keycloak (`:8180` ou `:8089`, realm `driveaway`, client `driveaway-gateway` & `driveaway-frontend`, rôles `ADMIN`, `CLIENT`).
   - Ajouter `spring-boot-starter-oauth2-resource-server` (JWT) **centralement sur l'API Gateway (`:8080`)** en mode WebFlux réactif (`SecurityWebFilterChain`) — en gardant `/swagger-ui.html`, `/v3/api-docs/**`, `/actuator/**` et `/api/*/v3/api-docs` accessibles ou documentés — puis brancher le login Keycloak dans Angular.
4. **Dockerisation complète (`docker-compose.yml` sur 1 seul PC) :**
   - Un `Dockerfile` multi-stage (Java 17 Maven + JRE 17 Alpine) par microservice + `eureka-server` + `api-gateway`.
   - Un `docker-compose.yml` racine lançant : `mysql` (avec init bases `vehicule_db`, `reservation_db`, `facturation_db`), `rabbitmq` (`5672` + UI `15672`), `keycloak`, `eureka-server`, `api-gateway`, les 6 microservices (`vehicule-service`, `agence-service`, `maintenance-service`, `reservation-service`, `facturation-service`, `utilisateur-service` + `notification-user`), et le frontend Angular, tous connectés par nom de service Docker (`EUREKA_SERVER_URL=http://eureka-server:8761/eureka/`, `SPRING_RABBITMQ_HOST=rabbitmq`).
