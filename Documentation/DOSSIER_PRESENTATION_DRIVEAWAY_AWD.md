# Dossier de Présentation & Référentiel Technique — Projet DriveAway (AWD)

> **Module** : Applications Web Distribuées (AWD · MT-41) — Année 2026–2027 — ESPRIT  
> **Branche active** : `api-gateway` (`DriveAway`)  
> **Objectif du document** : Référentiel complet pour la séance de suivi et la compréhension approfondie de l'architecture (existant, logique distribuée, synchrone vs asynchrone, RabbitMQ et Keycloak).

---

## 1. État d'Avancement Réel : Ce qui est Implémenté vs Ce qui est Prévu

Avant de présenter devant le jury ou la professeure, il est essentiel de distinguer clairement ce qui **tourne déjà dans le code** de ce qui relève de l'**architecture cible (prochaine étape)** :

| Brique Technique | Statut Actuel | Détails Vérifiés dans le Code |
| :--- | :---: | :--- |
| **Netflix Eureka Server** (`:8761`) | ✅ **Implémenté** | `Backend/eureka-server` actif avec `@EnableEurekaServer`, éviction rapide (5s) et filtrage réseau Tailscale/VMware. |
| **API Gateway** (`:8080`) | ✅ **Implémenté** | `Backend/api-gateway` sous Spring WebFlux / Netty (moteur réactif non-bloquant), client Eureka + LoadBalancer `lb://` + CORS centralisé. |
| **Monitoring & Dashboard Gateway** | ✅ **Implémenté** | `LoggingGlobalFilter` réactif (`Mono<Void>`) + `GatewayDashboardController` + interface live sur `http://localhost:8080/` + Actuator `/actuator/gateway/routes`. |
| **Microservice Véhicule** (`:8087`) | ✅ **Implémenté** | `Backend/vehicule-service` avec `@EnableDiscoveryClient`, base H2 isolée (`vehiculedb`), endpoints REST CRUD/Filtres/Stats, Swagger UI, Backoffice Thymeleaf (`/backoffice`), Actuator (`health`, `info`, `metrics`) + pont `eureka.client.healthcheck.enabled: true`. |
| **Communication Synchrone (Client -> Gateway -> MS)** | ✅ **Implémenté** | Requêtes HTTP/REST synchrones routées dynamiquement via `lb://VEHICULE-SERVICE`. |
| **Asynchrone Non-Bloquant (Interne Gateway)** | ✅ **Implémenté** | Architecture réactive Netty / Project Reactor (`Mono<Void>`) dans Spring Cloud Gateway et `LoggingGlobalFilter`. |
| **OpenFeign (Synchrone Inter-Microservices)** | ⏳ **Prévu (À venir)** | Endpoints cibles prêts côté véhicule (`PATCH /api/vehicules/{id}/statut`, `PATCH /{id}/kilometrage`), client `@FeignClient` à intégrer dans les services appelants (`reservation-service`, etc.). |
| **RabbitMQ (Asynchrone Événementiel Inter-MS)** | ❌ **Non implémenté** | Décrit dans l'architecture cible (`README.md`, `DOSSIER_TECHNIQUE_VEHICULES.md`), mais aucune dépendance `spring-boot-starter-amqp` ni `@RabbitListener` n'est encore présente dans les `pom.xml`. |
| **Keycloak (OAuth2 / OIDC / JWT)** | ❌ **Non implémenté** | Décrit dans `GUIDE_ARCHITECTURE_GATEWAY_EUREKA.md` (Edge Security), mais `spring-boot-starter-oauth2-resource-server` n'est pas encore ajouté à l'API Gateway. |
| **Spring Cloud Config Server** | ❌ **Non implémenté** | Le dossier `Backend/config-server` ne contient pour l'instant qu'un fichier `.gitkeep`. |

---

## 2. Matrice Officielle des Versions & Stack Technique

Toutes les versions ci-dessous proviennent directement des fichiers `pom.xml` et `package.json` du dépôt :

| Composant / Dépendance | Version Exacte | Rôle & Justification |
| :--- | :---: | :--- |
| **Java (JDK)** | **`17`** (`eureka-server`, `api-gateway`)<br>**`21`** (`vehicule-service`) | Versions LTS compatibles avec Spring Boot 3.2.x. |
| **Spring Boot (`spring-boot-starter-parent`)** | **`3.2.5`** | Socle applicatif commun à `eureka-server`, `api-gateway` et `vehicule-service`. |
| **Spring Cloud BOM (`spring-cloud-dependencies`)** | **`2023.0.1`** *(Leyton)* | Release Train officiel certifié compatible avec Spring Boot `3.2.x`. |
| **Spring Cloud Gateway** | Gérée par BOM **`2023.0.1`** | Reverse proxy réactif non-bloquant basé sur **Spring WebFlux** et **Netty**. |
| **Spring Cloud Netflix Eureka (Server & Client)** | Gérée par BOM **`2023.0.1`** | Annuaire de découverte dynamique et enregistrement des instances. |
| **Spring Cloud LoadBalancer** | Gérée par BOM **`2023.0.1`** | Équilibrage de charge côté client (`lb://`) en Round-Robin (remplace Netflix Ribbon). |
| **Spring Boot Actuator** | **`3.2.5`** | Exposition de `/actuator/health`, `/actuator/info`, `/actuator/metrics`, `/actuator/gateway/routes`. |
| **SpringDoc OpenAPI (`springdoc-openapi-starter-webmvc-ui`)** | **`2.5.0`** | Génération automatique de la documentation Swagger UI (`/swagger-ui.html`). |
| **H2 Database (`com.h2database:h2`)** | Gérée par Spring Boot **`3.2.5`** | Base SQL in-memory pour garantir l'isolation stricte (*Database-per-Service*) en développement. |
| **Thymeleaf (`spring-boot-starter-thymeleaf`)** | Gérée par Spring Boot **`3.2.5`** | Moteur de templates HTML côté serveur pour le Backoffice de gestion des véhicules (`/backoffice`). |
| **Frontend Angular (`@angular/core`, `@angular/cli`)** | **`21.2.x`** (`package.json`) | Application Web SPA cliente (`Frontend/DriveAway`). |

> [!IMPORTANT]
> **Pourquoi `Spring Boot 3.2.5` + `Spring Cloud 2023.0.1` ?**  
> Chaque train de versions Spring Cloud est strictement couplé à une branche Spring Boot. Ce couple `3.2.5` + `2023.0.1` garantit la compatibilité binaire entre Gateway, Eureka Client, LoadBalancer et Actuator, et évite les erreurs Maven liées à des versions inexistantes ou incompatibles.

---

## 3. Fiche Récapitulative des Services, Ports & Équipe

Cartographie des routes déclarées dans `Backend/api-gateway/src/main/resources/application.yml` :

| Composant / Microservice | Port Local | URL Directe | URL via API Gateway (`:8080`) | Rôle & Persistance |
| :--- | :---: | :--- | :--- | :--- |
| **`eureka-server`** | `8761` | `http://localhost:8761` | *N/A (Annuaire central)* | Registre de découverte dynamique des microservices |
| **`api-gateway`** | `8080` | `http://localhost:8080` | `http://localhost:8080/` | Point d'entrée unique, Load Balancer, CORS, Dashboard Logs |
| **`vehicule-service`** | `8087` | `http://localhost:8087/api/vehicules` | `http://localhost:8080/api/vehicules` | Véhicules, catégories, stats & Backoffice (H2: `vehiculedb`) |
| **`utilisateur-service`** | `8081` | `http://localhost:8081/api/utilisateurs` | `http://localhost:8080/api/utilisateurs` | Gestion des utilisateurs, profils & authentification |
| **`reservation-service`** | `8082` | `http://localhost:8082/api/reservations` | `http://localhost:8080/api/reservations` | Gestion des réservations & contrats |
| **`facturation-service`** | `8083` | `http://localhost:8083/api/factures` | `http://localhost:8080/api/factures` | Factures et comptabilité |
| **`paiement-service`** | `8084` | `http://localhost:8084/api/paiements` | `http://localhost:8080/api/paiements` | Gestion des paiements |
| **`agence-service`** | `8085` | `http://localhost:8085/api/agences` | `http://localhost:8080/api/agences` | Gestion des agences physiques |
| **`maintenance-service`** | `8086` | `http://localhost:8086/api/maintenance` | `http://localhost:8080/api/maintenance` | Entretiens, pannes et contrôles techniques |

---

## 4. Architecture & Schémas Techniques

### A. Architecture Actuelle (En Ligne & Fonctionnelle)

```mermaid
flowchart TB
    subgraph Clients["Clients Externes"]
        Web["Navigateur / Backoffice / Postman / Angular"]
    end

    subgraph Infra["Infrastructure Centrale (Port 8080 & 8761)"]
        Gateway["API GATEWAY (Port 8080)\nSpring WebFlux / Netty (Non-Bloquant)\n- Global CORS\n- LoadBalancer lb://\n- LoggingGlobalFilter + Dashboard"]
        Eureka["EUREKA SERVER (Port 8761)\nNetflix Eureka Registry\n- Enregistrement dynamique\n- Healthcheck Actuator"]
    end

    subgraph Services["Microservices Métier"]
        Vehicule["VEHICULE-SERVICE (Port 8087)\nH2: vehiculedb\nREST API + Thymeleaf + Actuator"]
        Others["Autres Microservices de l'Équipe\n(Utilisateur :8081, Reservation :8082,\nFacturation :8083, Agence :8085, Maintenance :8086)"]
    end

    Web -->|HTTP/REST Synchrone| Gateway
    Vehicule -.->|Register + Heartbeat + /actuator/health| Eureka
    Others -.->|Register + Heartbeat| Eureka
    Gateway -.->|Fetch Registry Cache| Eureka
    Gateway ===>|lb://VEHICULE-SERVICE| Vehicule
    Gateway ===>|lb://SERVICE-NAME| Others
```

### B. Architecture Cible Complète (Avec Keycloak & RabbitMQ)

```mermaid
flowchart LR
    Front["Angular :4200"] -->|1. Login| KC["Keycloak :8180\n(OAuth2 / OIDC)"]
    KC -->|2. JWT Access Token| Front
    Front -->|3. Requête + Bearer JWT| GW["API Gateway :8080\n(Vérifie JWT 1 seule fois)"]

    GW -->|4. HTTP Synchrone| Res["reservation-service"]
    GW -->|4. HTTP Synchrone| Veh["vehicule-service"]

    Res -->|5a. OpenFeign Synchrone\nVérifier dispo| Veh
    Res -->|5b. Publie Event\nlocation.terminee| RMQ["RabbitMQ :5672\n(Broker Asynchrone)"]
    Maint["maintenance-service"] -->|5b. Publie Event\nvehicule.immobilise| RMQ
    RMQ -->|6. @RabbitListener\nMAJ Statut / Km| Veh
    RMQ -->|6. @RabbitListener\nGénérer Facture| Fact["facturation-service"]
```

---

## 5. Comprendre la Communication Synchrone vs Asynchrone

Dans une architecture microservices, deux services peuvent communiquer de deux manières fondamentalement différentes :

### 1. La Communication Synchrone (Temps réel, Couplage temporel)
- **Principe** : Le service **A** envoie une requête au service **B** et **attend sa réponse** avant de continuer son traitement (comme un appel téléphonique).
- **Technologies utilisées en Spring** :
  - **REST via HTTP** (ex : Navigateur/Angular -> API Gateway -> `vehicule-service`).
  - **OpenFeign (`@FeignClient`)** ou **`RestClient` / `WebClient`** pour les appels d'un microservice vers un autre.
- **Quand l'utiliser dans DriveAway ?**
  - Quand la réponse est **indispensable immédiatement** pour répondre à l'utilisateur.
  - *Exemples* :
    - L'utilisateur ouvre le catalogue : `GET /api/vehicules` (il faut afficher la liste tout de suite).
    - `reservation-service` veut créer une réservation : il appelle `vehicule-service` pour savoir immédiatement si la voiture est `DISPONIBLE`.
- **Inconvénient** : Si `vehicule-service` est en panne ou très lent, `reservation-service` attend et risque de tomber en erreur (d'où l'utilité des Circuit Breakers comme Resilience4j).

### 2. La Communication Asynchrone (Différée, Découplage temporel)
Il existe **deux niveaux d'asynchrone** dans notre architecture — il est très important de ne pas les confondre devant la professeure :

#### Niveau A : L'Asynchrone Non-Bloquant dans le Moteur Réseau (Déjà Implémenté dans l'API Gateway)
- **Où ?** Dans `Backend/api-gateway` (Spring WebFlux + Netty + Project Reactor).
- **Comment ça marche ?** Contrairement à un serveur Tomcat classique (1 thread Java bloqué par requête HTTP en attente), Netty utilise une boucle d'événements (*Event Loop*). Lorsqu'une requête passe dans `LoggingGlobalFilter`, le code retourne un `Mono<Void>` non-bloquant : le thread est libéré pendant l'attente réseau vers `vehicule-service`, et le callback `.then(Mono.fromRunnable(...))` s'exécute uniquement quand la réponse revient.
- **Bénéfice** : La Gateway peut gérer beaucoup plus de requêtes simultanées avec peu de threads.

#### Niveau B : L'Asynchrone Événementiel via Message Broker (RabbitMQ — À Implémenter)
- **Principe** : Le service **A** publie un message (événement) dans un **intermédiaire (Broker)** et **continue immédiatement** son travail sans attendre que le service **B** traite le message (comme envoyer un SMS ou un e-mail).
- **Avantages majeurs** :
  1. **Découplage total** : `maintenance-service` n'a pas besoin que `vehicule-service` soit allumé à la seconde exacte où le mécanicien déclare une panne. Si `vehicule-service` redémarre, le message l'attend sagement dans la file RabbitMQ.
  2. **Performance client** : L'utilisateur reçoit sa confirmation de réservation en 50 ms sans attendre que la facture PDF soit générée et envoyée par mail.
  3. **Tolérance aux pannes** : En cas d'erreur de traitement, le message peut être réessayé ou envoyé vers une *Dead Letter Queue (DLQ)*.

### Tableau Comparatif Rapide

| Critère | Synchrone (HTTP / OpenFeign) | Asynchrone Événementiel (RabbitMQ / AMQP) |
| :--- | :--- | :--- |
| **Analogie** | Appel téléphonique | SMS / Boîte aux lettres |
| **Attente du résultat** | Oui, immédiate (`200 OK`) | Non (*Fire and Forget*) |
| **Si le destinataire est éteint** | Erreur immédiate (`503` / Timeout) | Le message reste en file et sera livré au redémarrage |
| **Cas d'usage DriveAway** | Consulter catalogue, vérifier disponibilité avant réservation | Générer facture, mettre à jour kilométrage après retour, immobiliser véhicule en maintenance |

---

## 6. RabbitMQ (Spring AMQP) : Est-ce fait ? Où et Comment l'Implémenter ?

### Réponse claire
- **Est-ce que nous avons déjà fait RabbitMQ dans le code ?** **Non, pas encore.** Aucun fichier `pom.xml`, `application.yml` ou classe Java de `api-gateway`, `eureka-server` ou `vehicule-service` ne contient actuellement de code RabbitMQ (`spring-boot-starter-amqp`).
- **Où doit-on l'implémenter ?**
  - **JAMAIS dans `eureka-server`** (qui n'est qu'un annuaire).
  - **PAS dans `api-gateway`** (la Gateway gère le trafic HTTP entrant Nord-Sud, pas les événements métier internes).
  - **UNIQUEMENT dans les microservices métier concernés** (Producteurs et Consommateurs) + un serveur **RabbitMQ** (via Docker).

### Comment RabbitMQ fonctionne (3 concepts clés)
1. **Producer (Émetteur)** : Envoie un message vers un **Exchange** avec une **Routing Key** (ex : `vehicule.immobilise`).
2. **Exchange & Queue (Broker RabbitMQ)** : L'Exchange route le message selon la clé vers la ou les **Queues** (files d'attente durables) liées (*Binding*).
3. **Consumer (Récepteur)** : Écoute une Queue précise via `@RabbitListener` et exécute l'action métier dès qu'un message arrive.

### Où le placer dans DriveAway (Cas d'Usage Réels)

| Événement (Routing Key) | Service Producteur (Envoie) | Service Consommateur (Écoute) | Action Déclenchée |
| :--- | :--- | :--- | :--- |
| `vehicule.immobilise` | `maintenance-service` | `vehicule-service` | Passe le véhicule au statut `IMMOBILISE_MAINTENANCE`. |
| `maintenance.terminee` | `maintenance-service` | `vehicule-service` | Repasse le véhicule au statut `DISPONIBLE`. |
| `location.terminee` | `reservation-service` | `vehicule-service` | Met à jour le `kilometrage` et remet le statut à `DISPONIBLE`. |
| `reservation.confirmee` | `reservation-service` | `facturation-service` | Crée automatiquement la facture en arrière-plan. |

### Squelette Technique d'Implémentation (Quand vous passerez à l'étape RabbitMQ)

1. **Lancer le serveur RabbitMQ (Docker)** :
   - Port AMQP (Java) : `5672`
   - Interface Web d'administration : `http://localhost:15672` (user/pass par défaut : `guest`/`guest`)
2. **Dépendance Maven (`pom.xml` des microservices producteurs & consommateurs)** :
   ```xml
   <dependency>
       <groupId>org.springframework.boot</groupId>
       <artifactId>spring-boot-starter-amqp</artifactId>
   </dependency>
   ```
3. **Configuration (`application.yml`)** :
   ```yaml
   spring:
     rabbitmq:
       host: localhost
       port: 5672
   ```
4. **Côté Producteur (ex : `maintenance-service`)** :
   ```java
   rabbitTemplate.convertAndSend("driveaway.exchange", "vehicule.immobilise", vehiculeId);
   ```
5. **Côté Consommateur (ex : `vehicule-service`)** :
   ```java
   @RabbitListener(queues = "vehicule.maintenance.queue")
   public void onVehiculeImmobilise(Long vehiculeId) {
       vehiculeService.updateStatut(vehiculeId, "IMMOBILISE_MAINTENANCE");
   }
   ```

---

## 7. Keycloak (Sécurité Centralisée OAuth2 / OIDC / JWT) : Comment ça Marche ?

### Réponse claire
- **Est-ce que Keycloak est déjà implémenté dans le code ?** **Non, pas encore.** Il est documenté dans notre guide d'architecture (`GUIDE_ARCHITECTURE_GATEWAY_EUREKA.md`), mais la sécurité n'est pas encore activée dans `api-gateway/pom.xml` afin de faciliter les tests d'intégration du suivi.
- **Où doit-on l'implémenter ?**
  - **Pattern "Edge Security / Gateway Offloading"** : On le configure **en priorité une seule fois dans l'`api-gateway`** (qui joue le rôle de *OAuth2 Resource Server*), en lien avec un serveur **Keycloak** (ex : port `8180` ou `8088`) et le **Frontend Angular** (qui redirige l'utilisateur vers la page de login Keycloak).

### Pourquoi centraliser la sécurité sur la Gateway ?
- **Sans Gateway** : Chaque étudiant (6 microservices) doit configurer Spring Security, les clés publiques Keycloak et le décodage JWT dans son propre projet.
- **Avec la Gateway** :
  1. L'utilisateur se connecte sur **Keycloak** depuis **Angular** et reçoit un **JWT (JSON Web Token)** signé cryptographiquement, contenant son identité et ses rôles (`ROLE_CLIENT`, `ROLE_AGENT`, `ROLE_ADMIN`).
  2. Angular envoie chaque requête vers `http://localhost:8080/api/...` avec le header HTTP :
     `Authorization: Bearer <eyJhbGciOiJSUzI1NiIs...>`
  3. **L'API Gateway intercepte la requête à la porte d'entrée** :
     - Elle récupère les clés publiques de Keycloak (`jwk-set-uri`) et vérifie la signature + la date d'expiration du JWT.
     - Elle vérifie les autorisations sur les routes (ex : `GET /api/vehicules/**` public ou authentifié, `POST/DELETE /api/vehicules/**` réservé à `ROLE_ADMIN` / `ROLE_AGENT`).
     - **Token invalide/absent** -> Rejet immédiat (`401 Unauthorized` ou `403 Forbidden`) avant même de toucher le microservice !
     - **Token valide** -> La requête est transmise au microservice cible via Eureka (`lb://`).

### Ce qu'il faudra ajouter dans `api-gateway` pour l'activer
1. **Dans `Backend/api-gateway/pom.xml`** :
   - `spring-boot-starter-security` (ou `spring-boot-starter-oauth2-resource-server` en mode réactif WebFlux).
2. **Dans `Backend/api-gateway/src/main/resources/application.yml`** :
   ```yaml
   spring:
     security:
       oauth2:
         resourceserver:
           jwt:
             issuer-uri: http://localhost:8180/realms/driveaway-realm
   ```
3. **Une classe `SecurityConfig` annotée `@EnableWebFluxSecurity`** dans `api-gateway` définissant `SecurityWebFilterChain` (obligatoire en WebFlux car la Gateway n'utilise pas Spring MVC).

---

## 8. Cartographie Exacte du Code Existant (Liens Cliquables)

Voici où chaque concept implémenté aujourd'hui se trouve exactement dans votre workspace :

### 1. Eureka Server (`Backend/eureka-server`)
- **Classe principale** : [`EurekaServerApplication.java`](file:///c:/Users/achre/Downloads/projet%20web%20distrubué/DriveAway/Backend/eureka-server/src/main/java/com/driveaway/eureka/EurekaServerApplication.java#L13-L35)
  - Annotation `@EnableEurekaServer` (ligne 14).
  - Affichage des URLs locale et réseau au démarrage (lignes 24-34).
- **Configuration** : [`application.yml`](file:///c:/Users/achre/Downloads/projet%20web%20distrubué/DriveAway/Backend/eureka-server/src/main/resources/application.yml#L1-L36)
  - Port `8761` (ligne 2).
  - `register-with-eureka: false` et `fetch-registry: false` (lignes 23-24) car c'est le serveur lui-même.
  - `enable-self-preservation: false` et `eviction-interval-timer-in-ms: 5000` (lignes 29-30) pour nettoyer rapidement les instances arrêtées en démo.
  - Filtrage des cartes virtuelles (`VMnet.*`, `VMware.*`, `vEthernet.*`) via `spring.cloud.inetutils` (lignes 8-15).
- **Dépendances** : [`pom.xml`](file:///c:/Users/achre/Downloads/projet%20web%20distrubué/DriveAway/Backend/eureka-server/pom.xml#L7-L36) (`spring-cloud-starter-netflix-eureka-server`, `spring-boot-starter-actuator`).

### 2. API Gateway (`Backend/api-gateway`)
- **Classe principale** : [`ApiGatewayApplication.java`](file:///c:/Users/achre/Downloads/projet%20web%20distrubué/DriveAway/Backend/api-gateway/src/main/java/com/driveaway/gateway/ApiGatewayApplication.java#L13-L39)
  - Démarre le serveur Netty réactif et affiche les URLs d'audit/santé au démarrage.
- **Routes, LoadBalancer, CORS & Eureka Client** : [`application.yml`](file:///c:/Users/achre/Downloads/projet%20web%20distrubué/DriveAway/Backend/api-gateway/src/main/resources/application.yml#L1-L135)
  - Port `8080` (ligne 2).
  - Global CORS (lignes 21-35).
  - `discovery.locator.enabled: true` (lignes 41-44) : découverte automatique des routes Eureka.
  - Routes explicites `lb://...` pour les 6 microservices (lignes 49-94).
  - Enregistrement Eureka avec support multi-PC via variable `${EUREKA_SERVER_URL:http://localhost:8761/eureka/}` (lignes 100-113).
  - Exposition Actuator `health,info,metrics,gateway` (lignes 118-127).
- **Dépendances** : [`pom.xml`](file:///c:/Users/achre/Downloads/projet%20web%20distrubué/DriveAway/Backend/api-gateway/pom.xml#L25-L49)
  - `spring-cloud-starter-gateway`, `spring-cloud-starter-netflix-eureka-client`, `spring-cloud-starter-loadbalancer`, `spring-boot-starter-actuator`.
- **Filtre Réactif de Monitoring** : [`LoggingGlobalFilter.java`](file:///c:/Users/achre/Downloads/projet%20web%20distrubué/DriveAway/Backend/api-gateway/src/main/java/com/driveaway/gateway/filter/LoggingGlobalFilter.java#L24-L88)
  - Capture méthode, chemin, IP client, service cible résolu, code HTTP et latence en ms dans `RECENT_LOGS` (`ConcurrentLinkedDeque`, max 60 entrées) en mode asynchrone réactif (`Mono<Void>`).
- **Dashboard Web & API d'Audit** :
  - [`GatewayDashboardController.java`](file:///c:/Users/achre/Downloads/projet%20web%20distrubué/DriveAway/Backend/api-gateway/src/main/java/com/driveaway/gateway/controller/GatewayDashboardController.java#L13-L38) (`/api/gateway/logs`, `/api/gateway/status`).
  - [`index.html`](file:///c:/Users/achre/Downloads/projet%20web%20distrubué/DriveAway/Backend/api-gateway/src/main/resources/static/index.html) (`http://localhost:8080/`).

### 3. Microservice Véhicule (`Backend/vehicule-service`)
- **Classe principale** : [`VehiculeServiceApplication.java`](file:///c:/Users/achre/Downloads/projet%20web%20distrubué/DriveAway/Backend/vehicule-service/src/main/java/com/driveaway/vehicule/VehiculeServiceApplication.java#L7-L14) (`@EnableDiscoveryClient`).
- **Configuration** : [`application.yml`](file:///c:/Users/achre/Downloads/projet%20web%20distrubué/DriveAway/Backend/vehicule-service/src/main/resources/application.yml#L1-L88)
  - Port `8087`, base H2 `jdbc:h2:mem:vehiculedb` (lignes 2, 19-28).
  - Pont Actuator-Eureka : `eureka.client.healthcheck.enabled: true` (lignes 56-57).
  - Exposition Actuator : `health, info, metrics` + `info.app.*` (lignes 70-88).
- **API REST Véhicules** : [`VehiculeController.java`](file:///c:/Users/achre/Downloads/projet%20web%20distrubué/DriveAway/Backend/vehicule-service/src/main/java/com/driveaway/vehicule/controller/VehiculeController.java#L25-L174) (CRUD, pagination, filtres, `PATCH /{id}/statut`, `PATCH /{id}/kilometrage`, statistiques).
- **API REST Catégories** : [`CategorieController.java`](file:///c:/Users/achre/Downloads/projet%20web%20distrubué/DriveAway/Backend/vehicule-service/src/main/java/com/driveaway/vehicule/controller/CategorieController.java#L26-L130).
- **Backoffice Thymeleaf** : [`BackofficeController.java`](file:///c:/Users/achre/Downloads/projet%20web%20distrubué/DriveAway/Backend/vehicule-service/src/main/java/com/driveaway/vehicule/controller/BackofficeController.java#L15-L224) (`/backoffice`, `/backoffice/vehicules/new`, `/backoffice/categories/new`).

---

## 9. URLs de Test, Monitoring & Démonstration Pas-à-Pas

### Grille des URLs à ouvrir devant la professeure

| Ordre | URL à Ouvrir | Ce que ça prouve |
| :---: | :--- | :--- |
| **1** | `http://localhost:8761` | **Eureka Server** : `API-GATEWAY` et `VEHICULE-SERVICE` (et les services des collègues connectés via Tailscale `100.78.116.80:8761`) sont enregistrés et `UP`. |
| **2** | `http://localhost:8080/api/vehicules` | **Routage API Gateway + Load Balancer** : Appel via le port unique `8080`, résolu dynamiquement via `lb://VEHICULE-SERVICE`. |
| **3** | `http://localhost:8080/backoffice` | **Interface Métier via Gateway** : Dashboard et formulaires Thymeleaf (`vehicules/new`, `categories/new`) servis de façon transparente à travers la Gateway. |
| **4** | `http://localhost:8080/actuator/gateway/routes` | **Observabilité Routes (Atelier 2)** : Liste JSON en direct des routes et prédicats chargés par Spring Cloud Gateway. |
| **5** | `http://localhost:8087/actuator/health` | **Observabilité Santé (Atelier 2)** : Détails de santé (`db`, `diskSpace`) propagés à Eureka via `healthcheck.enabled=true`. |
| **6** | `http://localhost:8080/` | **Dashboard Live API Gateway** : Historique temps réel des requêtes interceptées par `LoggingGlobalFilter` (méthode, IP, latence ms, statut HTTP). |
| **7** | `http://localhost:8087/swagger-ui.html` | **Contrat d'API OpenAPI** : Documentation interactive de tous les endpoints de `vehicule-service`. |

### Script Oral Rapide (en Français)

1. **Terminaux IntelliJ** :  
   > *"Madame, voici nos 3 briques principales actives sous Spring Boot 3.2.5 et Spring Cloud 2023.0.1 : `eureka-server` sur le port 8761, `api-gateway` (Netty/WebFlux) sur le port 8080, et `vehicule-service` sur le port 8087 avec sa base H2 isolée (Database-per-Service)."*
2. **Eureka (`http://localhost:8761`)** :  
   > *"Les services s'enregistrent dynamiquement sans IP codée en dur. Conformément à l'Atelier 2, le pont Actuator (`eureka.client.healthcheck.enabled=true`) garantit qu'un service dont la base de données tombe bascule immédiatement en `DOWN` dans Eureka."*
3. **API Gateway & Load Balancer (`http://localhost:8080/api/vehicules` et `/backoffice`)** :  
   > *"Le client n'appelle qu'un seul point d'entrée (`:8080`). La Gateway est elle-même client Eureka : elle résout `lb://VEHICULE-SERVICE` grâce à Spring Cloud LoadBalancer (Round-Robin côté client) et centralise la configuration CORS."*
4. **Monitoring & Perspectives (`http://localhost:8080/` et `/actuator/gateway/routes`)** :  
   > *"Notre `LoggingGlobalFilter` réactif (`Mono<Void>`) trace de manière non-bloquante chaque requête sur le dashboard en direct. Pour la suite, nous avons déjà préparé les endpoints de transition d'état (`/statut`, `/kilometrage`) afin d'intégrer OpenFeign pour les appels synchrones inter-services, RabbitMQ pour la messagerie asynchrone événementielle, et Keycloak en Edge Security sur la Gateway."*

---

## 10. Réponses Claires aux Questions Fréquentes du Jury

1. **« Votre API Gateway est-elle asynchrone ? Et avez-vous fait RabbitMQ ? »**
   > *« Il faut distinguer deux niveaux : au niveau du serveur HTTP, notre API Gateway repose sur Spring WebFlux et Netty, donc son traitement des requêtes et notre `LoggingGlobalFilter` (`Mono<Void>`) sont **asynchrones et non-bloquants**. En revanche, pour la communication asynchrone **événementielle inter-microservices** via **RabbitMQ (Spring AMQP)**, elle est définie dans notre architecture cible pour découpler la maintenance, la réservation et la facturation, et fait partie de la prochaine itération d'implémentation — les endpoints métier sont déjà prêts côté véhicule. »*

2. **« Où placez-vous Keycloak et pourquoi pas dans chaque microservice ? »**
   > *« Nous appliquons le pattern **Edge Security (Gateway Offloading)** : Keycloak émet le jeton JWT au frontend Angular, et seule l'**API Gateway** vérifie la signature cryptographique et les rôles à l'entrée (`:8080`). Cela évite de dupliquer la configuration OAuth2 dans les 6 microservices. »*

3. **« Avez-vous un Load Balancer ? Comment fonctionne `lb://` ? »**
   > *« Oui, via `spring-cloud-starter-loadbalancer`. C'est du **Client-Side Load Balancing** : la Gateway récupère le registre des instances depuis Eureka et répartit dynamiquement les requêtes (Round-Robin par défaut) vers les instances `UP` sans adresse IP en dur. »*

4. **« Pourquoi chaque service a sa propre base de données ? »**
   > *« Pour respecter le pattern **Database-per-Service** : chaque microservice est autonome sur son schéma et sa persistance, ce qui évite un couplage fort et un point de défaillance unique (SPOF). »*
