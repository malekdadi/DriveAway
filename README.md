# DriveAway Facturation

Projet Maven Java 17, Spring Boot 3.2.5 et Spring Cloud 2023.0.1.
Le service `facturation-service` écoute sur le port 8083 et s'inscrit
sous `FACTURATION-SERVICE` dans le registre Eureka central d'Achref.

## Compiler et démarrer

Depuis la racine du projet, avec Java 17 et Maven dans le PATH :

```powershell
mvn clean package -DskipTests
.\Lancer-Facturation.cmd
```

Le lanceur démarre uniquement la facturation. Le registre central est
`http://100.78.116.80:8761/eureka/` et le Gateway central est sur le port
8080 de la même machine. Le service annonce `100.92.208.91:8083`.
Pour modifier ces valeurs, utiliser `EUREKA_SERVER_URL`,
`EUREKA_INSTANCE_IP` et `PORT`.

Le Gateway et Eureka sont fournis par l’équipe. Pour tester la facturation
avec un registre local démarré séparément,
définir dans le terminal du service :

```powershell
$env:EUREKA_SERVER_URL = 'http://127.0.0.1:8761/eureka/'
$env:EUREKA_INSTANCE_IP = '127.0.0.1'
.\Lancer-Facturation.cmd
```

Pour un essai direct sur le port 8083 sans registre, définir
`$env:EUREKA_CLIENT_ENABLED = 'false'` avant de lancer le service.

## Intégration dans le dépôt d’équipe

Les modules sont dans `Backend/facturation-service/` et
`Backend/paiement-consumer-test/`. Lors de la préparation de la fusion,
reprendre ces deux dossiers, leur POM parent et le lanceur. Une fusion
directe de la branche autonome `facturation`
emporterait aussi ses suppressions historiques dans `Backend/`,
`Frontend/` et `Documentation/`. Les services d’infrastructure sont
maintenus par l’équipe sous `Backend/`.

## Base de données

Le service utilise MySQL sur `127.0.0.1:3306/driveaway` par défaut.
Les variables Spring Boot `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`
et `SPRING_DATASOURCE_PASSWORD` permettent de changer la connexion. Les
variables `DB_URL`, `DB_USER` et `DB_PASSWORD` restent utilisables. Créer
la base `driveaway` avant le premier démarrage.
Spring crée les tables absentes à partir de
[schema.sql](Backend/facturation-service/src/main/resources/schema.sql).

Si MySQL est inaccessible au démarrage, le service utilise une base H2
en mémoire pendant toute cette exécution. Les écritures H2 disparaissent
à l'arrêt et ne sont pas transférées à MySQL. Redémarrer le service quand
MySQL redevient disponible. Une erreur d'identifiants ou de schéma reste
une erreur de configuration.

## Vérifier

- `mvn test` lance les tests de facturation sur H2 avec un service Véhicules simulé et compile le consommateur RabbitMQ.
- [Santé locale](http://127.0.0.1:8083/actuator/health) indique le moteur actif.
- [Tableau de bord local](http://127.0.0.1:8083/test-facturation.html) permet de tester les factures.
- [OpenAPI](http://127.0.0.1:8083/v3/api-docs) et [Swagger UI](http://127.0.0.1:8083/swagger-ui.html) sont servis par la facturation.
- Le dashboard Eureka d'Achref doit afficher `FACTURATION-SERVICE` en `UP`.
- Si le Gateway d'Achref route `/api/factures` vers `lb://facturation-service`,
  tester `http://100.78.116.80:8080/api/factures`.
- Avec la découverte Eureka activée sur le Gateway, le portail Swagger unifié
  peut charger la spécification via `/facturation-service/v3/api-docs`.
- La [page de test via le Gateway](http://100.78.116.80:8080/facturation-service/test-facturation.html)
  utilise `/facturation-service/api/factures/vehicules`. Le même catalogue
  répond directement sur `/api/factures/vehicules` sur le port 8083.

Le catalogue de facturation interroge `vehicule-service` via Eureka et se
replie sur le catalogue local si le service distant est indisponible. Les
identifiants distants portent le préfixe `vehicule-` pour préserver les
identifiants locaux déjà utilisés. Comme l’API Véhicules ne fournit aucun
prix journalier, seuls les modèles qui correspondent à un tarif local
peuvent être facturés. Les autres restent disponibles pour les cautions.

Configurer SMTP et Konnect par variables d'environnement. Les paramètres
sont dans [application.properties](Backend/facturation-service/src/main/resources/application.properties).
