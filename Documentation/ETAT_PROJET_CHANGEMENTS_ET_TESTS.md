# État du Projet, Historique Avant / Après & Guide de Test Local — DriveAway

> **Branche active** : `api-gateway` (`DriveAway`)  
> **Périmètre couvert** : Uniquement vos 3 modules (`eureka-server`, `api-gateway`, `vehicule-service`).  
> **Dernière mise à jour** : État exact vérifié après compilation Maven et inspection `git diff` / `git log`.

---

## 1. Évolution Complète : Avant vs. Après (Depuis le Début)

### A. Phase 1 — Historique déjà commité sur `api-gateway`
Les corrections et fonctionnalités suivantes ont déjà été intégrées et validées dans votre historique Git :

| Commit | Avant (Problème / État initial) | Après (Solution en place) |
| :--- | :--- | :--- |
| `f0d78ab` / `4daf3ee` | Services dispersés sans registre commun. | Création de `Backend/eureka-server` (`:8761`) et regroupement de `eureka-server`, `api-gateway`, `vehicule-service` sur la branche `api-gateway`. |
| `7746b2e` | `api-gateway` retournait `503 Service Unavailable` sur `/api/vehicules` et `/backoffice` car `vehicule-service` avait `eureka.client.enabled: false`. | Activation d'Eureka dans `vehicule-service` (`enabled: true`, `healthcheck.enabled: true`) et ajout explicite de `/backoffice` dans les routes Gateway. |
| `d14cd1c` / `b973f3d` / `20d832b` | Spring Cloud annonçait la carte virtuelle VMware `192.168.0.1` (injoignable depuis d'autres PCs → `ERR_CONNECTION_TIMED_OUT`). | Configuration dynamique `spring.cloud.inetutils` ignorant `VMnet.*`, `VMware.*`, `vEthernet.*` et privilégiant `100.` (Tailscale) / `192.168.1.` sur les 3 modules. |
| `5ce1769` | Aucune visibilité graphique sur le trafic passant par la Gateway. | Ajout de `LoggingGlobalFilter` + `GatewayDashboardController` + interface Web Live (`http://localhost:8080/`). |
| `a86d001` | Routes limitées aux premiers services. | Ajout des routes et du mapping pour `user-service` / `utilisateur-service` et `maintenance-service`. |

---

### B. Phase 2 — Nouvelles Corrections & Valeur Ajoutée (Modifications Actuelles Non Encore Commitées)

| Fichier modifié / ajouté | Avant | Après (Ce qui a été amélioré) |
| :--- | :--- | :--- |
| [`ApiGatewayApplication.java`](file:///c:/Users/achre/Downloads/projet%20web%20distrubué/DriveAway/Backend/api-gateway/src/main/java/com/driveaway/gateway/ApiGatewayApplication.java#L14-L16) | Uniquement `@SpringBootApplication`. | Ajout explicite de **`@EnableDiscoveryClient`** (conformité directe avec Atelier n°6 Parties 1 & 3). |
| [`VehiculeLoadBalancerConfig.java`](file:///c:/Users/achre/Downloads/projet%20web%20distrubué/DriveAway/Backend/api-gateway/src/main/java/com/driveaway/gateway/config/VehiculeLoadBalancerConfig.java) *(Nouveau)* | Algorithme par défaut (**Round-Robin**) silencieux pour tous les services. | **Valeur ajoutée Atelier n°6 :** Implémentation d'un **`RandomLoadBalancer`** (sans `@Configuration` pour rester isolé, conformément au Chapitre 6) avec **journalisation en clair** (`⚖️ [LOAD-BALANCER: RANDOM] Service=... -> Selected=<IP>:<PORT>`). |
| [`LoadBalancerConfig.java`](file:///c:/Users/achre/Downloads/projet%20web%20distrubué/DriveAway/Backend/api-gateway/src/main/java/com/driveaway/gateway/config/LoadBalancerConfig.java) *(Nouveau)* | Aucune configuration `@LoadBalancerClient` dédiée. | Applique `VehiculeLoadBalancerConfig` (`RandomLoadBalancer`) **uniquement** à `VEHICULE-SERVICE` / `vehicule-service`, tout en laissant les autres services en Round-Robin. |
| [`api-gateway/application.yml`](file:///c:/Users/achre/Downloads/projet%20web%20distrubué/DriveAway/Backend/api-gateway/src/main/resources/application.yml#L8-L131) | 1. Collision de routes : `paiement-service-routes` (`PAIEMENT-SERVICE`) bloquait `/api/factures` & `/api/paiements` devant `FACTURATION-SERVICE`.<br>2. Cache LoadBalancer par défaut à `35s`.<br>3. Logs `gateway` en `INFO` (sans `reactor.netty.http.client`). | 1. Suppression de la route morte `paiement-service-routes` ; `facturation-service-routes` (`lb://FACTURATION-SERVICE`) capture `/api/factures/**`, `/api/paiements/**`, `/api/cautions/**`, `/api/stripe/webhook`.<br>2. **`loadbalancer.cache.ttl: 10s`** (rafraîchissement rapide pour démos multi-instances).<br>3. Logs `DEBUG` pour `org.springframework.cloud.gateway` et `reactor.netty.http.client` (Atelier n°6 Q2.b). |
| [`LoggingGlobalFilter.java`](file:///c:/Users/achre/Downloads/projet%20web%20distrubué/DriveAway/Backend/api-gateway/src/main/java/com/driveaway/gateway/filter/LoggingGlobalFilter.java#L50-L78) | N'affichait que l'IP (`targetUri.getHost()`), sans le port. | Affiche **`host:port`** (`100.78.116.80:8087` vs `:8097`) dans la console **et** dans le Dashboard Live (`http://localhost:8080/`), plus support `/api/cautions` & `/api/stripe/webhook`. |
| [`vehicule-service/application.yml`](file:///c:/Users/achre/Downloads/projet%20web%20distrubué/DriveAway/Backend/vehicule-service/src/main/resources/application.yml#L52) | `defaultZone: http://localhost:8761/eureka/` codé en dur. | **`${EUREKA_SERVER_URL:http://localhost:8761/eureka/}`** — fonctionne en local maintenant **et** dans Docker sur un seul PC pour la validation finale. |
| [`VehiculeServiceApplicationTests.java`](file:///c:/Users/achre/Downloads/projet%20web%20distrubué/DriveAway/Backend/vehicule-service/src/test/java/com/driveaway/vehicule/VehiculeServiceApplicationTests.java#L6-L8) | `@SpringBootTest` tentait de contacter Eureka pendant `mvn test`. | Ajout de `eureka.client.enabled=false` pour que le test unitaire démarre vite et de façon isolée. |

---

## 2. Ce que Contient le Projet Aujourd'hui (État Actuel)

### Vos 3 Modules Actifs (`Backend/`)
| Module | Port | Rôle & Fonctionnalités Actives | Versions |
| :--- | :---: | :--- | :--- |
| **`eureka-server`** | `8761` | Serveur de découverte Netflix Eureka (`@EnableEurekaServer`), éviction rapide en lab (`5s`), filtrage cartes VMware, Actuator (`health, info`). | Boot `3.2.5` · Cloud `2023.0.1` · Java `17` |
| **`api-gateway`** | `8080` | Passerelle réactive WebFlux/Netty (`@EnableDiscoveryClient`), CORS global, Discovery Locator dynamique, routes `lb://`, **`RandomLoadBalancer` loggé** sur `VEHICULE-SERVICE`, `LoggingGlobalFilter` (`host:port`), Dashboard Live (`/`), Actuator (`health, info, metrics, gateway`). | Boot `3.2.5` · Cloud `2023.0.1` · Java `17` |
| **`vehicule-service`** | `8087` | Microservice CRUD & filtres (`VehiculeController`, `CategorieController`), Backoffice HTML Thymeleaf (`/backoffice`), base H2 isolée (`vehiculedb`), upload d'images, Swagger (`2.5.0`), Actuator + pont `eureka.client.healthcheck.enabled: true`. | Boot `3.2.5` · Cloud `2023.0.1` · Java `21` |

### Ce qui N'est Pas Encore Intégré (Prochaines Étapes)
- **RabbitMQ (`spring-boot-starter-amqp`)** dans `vehicule-service` : Broker RabbitMQ + Erlang déjà installé sur votre machine (`http://localhost:15672/#/`), reste à décider/brancher le Consumer/Producer Java si vous souhaitez l'intégrer dans `vehicule-service`.
- **OpenFeign** : `vehicule-service` est déjà prêt comme *Fournisseur* (DTOs + endpoints `/statut`, `/kilometrage`) ; les *Consommateurs* (`reservation-service`, `maintenance-service`) appartiennent aux branches de vos coéquipiers.
- **Unified Swagger sur Gateway (`webflux-ui`) & Postman `.json`** : Optionnel car vous avez déjà Swagger sur `:8087` + votre Backoffice HTML `/backoffice` + Dashboard `:8080/`.
- **Keycloak (OAuth2/JWT)** & **Docker Compose** (validation finale sur un seul PC).

*(Note pour la future intégration avec Wissal : dans `api-gateway/application.yml`, `utilisateur-service-routes` est listé avant `user-service-routes` avec les mêmes chemins ; assurez-vous qu'elle enregistre son service sous `utilisateur-service`, ou inversez/séparez les chemins le moment venu.)*

---

## 3. Guide de Test Local (En Solo, Sans Vos Coéquipiers)

### Étape 1 — Lancer vos 3 Services dans IntelliJ (dans cet ordre)
1. **Démarrez `EurekaServerApplication`** (`Backend/eureka-server`) → attendez `📡 Eureka Discovery Server is RUNNING!` sur `8761`.
2. **Démarrez `VehiculeServiceApplication`** (`Backend/vehicule-service`) → tourne sur `8087`.
3. **Démarrez `ApiGatewayApplication`** (`Backend/api-gateway`) → tourne sur `8080`.
4. Attendez ~15–30 secondes que les deux clients terminent leur enregistrement Eureka.

---

### Étape 2 — Vérifier le Fonctionnement Normal (1 Instance)
Ouvrez ces URLs dans votre navigateur :

| Test | URL à ouvrir | Résultat attendu |
| :--- | :--- | :--- |
| **1. Annuaire Eureka** | `http://localhost:8761` | Vous voyez **`API-GATEWAY`** (`UP (1)`) et **`VEHICULE-SERVICE`** (`UP (1)`). |
| **2. API via Gateway** | `http://localhost:8080/api/vehicules` | Liste JSON des véhicules renvoyée via le port `8080`. |
| **3. Backoffice HTML** | `http://localhost:8080/backoffice` | Votre interface Thymeleaf complète (Dashboard, Ajout Véhicule/Catégorie) passe par la Gateway. |
| **4. Dashboard Live Gateway** | `http://localhost:8080/` | Tableau en temps réel montrant vos requêtes avec `Target: lb://<IP>:8087`. |
| **5. Routes & Santé Actuator** | `http://localhost:8080/actuator/gateway/routes`<br>`http://localhost:8087/actuator/health` | JSON des 6 routes Gateway + `{"status":"UP","components":{"db":{"status":"UP"}...}}`. |
| **6. Swagger Véhicules** | `http://localhost:8087/swagger-ui.html` | Interface OpenAPI interactive de `vehicule-service`. |

---

### Étape 3 — Tester la Valeur Ajoutée : 2 Instances + `RandomLoadBalancer`
Cette démonstration prouve à la professeure le **Client-Side Load Balancing dynamique non-défaut (`RandomLoadBalancer`)** :

1. **Laissez tourner** `eureka-server` (`8761`), `api-gateway` (`8080`) et `vehicule-service` #1 (`8087`).
2. **Lancez une 2ᵉ instance de `vehicule-service` sur le port `8097`** (au choix) :
   * **Option A (IntelliJ IDEA)** :
     - Menu déroulant Run en haut → *Edit Configurations...* → sélectionnez `VehiculeServiceApplication`.
     - Cliquez sur *Modify options* → cochez **Allow multiple instances**.
     - Cliquez sur *Duplicate Configuration* (ou ajoutez temporairement `--server.port=8097` dans *Program arguments*) et lancez cette 2ᵉ configuration.
   * **Option B (Terminal PowerShell dans `DriveAway\Backend\vehicule-service`)** :
     ```powershell
     ..\eureka-server\mvnw.cmd spring-boot:run -Dspring-boot.run.arguments="--server.port=8097"
     ```
     *(Astuce : `api-gateway\.mvn\wrapper\maven-wrapper.jar` étant absent, utilisez toujours `..\eureka-server\mvnw.cmd` si vous lancez Maven en ligne de commande pour un autre module.)*
3. **Vérifiez Eureka (`http://localhost:8761`)** :
   - Après ~15–30s, la ligne **`VEHICULE-SERVICE`** affiche **`UP (2)`** avec deux liens : `...:8087` et `...:8097`.
4. **Déclenchez le trafic** :
   - Attendez 10 secondes (votre nouveau `cache.ttl: 10s`), puis rafraîchissez **`http://localhost:8080/api/vehicules`** 8 à 10 fois.
5. **Observez la preuve à 3 endroits** :
   * **Console `api-gateway` dans IntelliJ** :
     ```text
     ⚖️ [LOAD-BALANCER: RANDOM] Service=VEHICULE-SERVICE -> Selected=<IP>:8097 (InstanceId=vehicule-service:8097)
     ⚖️ [LOAD-BALANCER: RANDOM] Service=VEHICULE-SERVICE -> Selected=<IP>:8087 (InstanceId=vehicule-service:8087)
     ⚖️ [LOAD-BALANCER: RANDOM] Service=VEHICULE-SERVICE -> Selected=<IP>:8087 (InstanceId=vehicule-service:8087)
     ```
     *(Remarquez que l'ordre est aléatoire — par ex. `8097, 8087, 8087, 8097` — contrairement au `RoundRobin` strict `8087, 8097, 8087, 8097`.)*
   * **Dashboard Live Gateway (`http://localhost:8080/`)** :
     La colonne **Target** alterne aléatoirement entre `lb://<IP>:8087` et `lb://<IP>:8097`.
   * **Consoles des 2 instances `vehicule-service`** :
     Les requêtes SQL Hibernate (`show-sql: true`) apparaissent dans les deux onglets selon l'instance choisie.

---

### Étape 4 — Vérifier RabbitMQ Localement (`:15672`)
1. Ouvrez `http://localhost:15672/#/` (identifiants par défaut : `guest` / `guest`).
2. Vérifiez que l'interface affiche votre nœud actif (avec **Erlang** et **RabbitMQ** en haut) et le port AMQP **`5672`** à l'écoute.
3. Quand vous déciderez de connecter `vehicule-service` à RabbitMQ, il suffira d'ajouter `spring-boot-starter-amqp`, `RabbitMQConfig`, et un Consumer/Producer.

---

## 4. Rappel Commandes Git (Quand Vous Serez Prêt à Sauvegarder)

Avant de pousser vos améliorations d'aujourd'hui sur votre branche `api-gateway` :
```powershell
git status
git add Backend/api-gateway Backend/vehicule-service Documentation/
git commit -m "feat(gateway): add isolated RandomLoadBalancer for vehicule-service, fix routes, and prep Docker env"
```
