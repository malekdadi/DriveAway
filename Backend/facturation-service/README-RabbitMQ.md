# Atelier RabbitMQ dans DriveAway

Lorsqu’un paiement est confirmé, `facturation-service` publie un message texte dans
`paiementQueue`. Le consommateur l’affiche dans sa console. Le module
`paiement-consumer-test` joue le rôle de Réservation, dont le code est absent
du workspace de facturation.

```text
Paiement confirmé dans MySQL
  → validation de la transaction
  → PaiementProducer
  → échange RabbitMQ par défaut, routage paiementQueue
  → file durable paiementQueue
  → PaiementConsumer
```

## Code et fichiers

- Le [POM racine](pom.xml) déclare le module de test. Les POM des deux
  applications ajoutent `spring-boot-starter-amqp` avec Spring Boot 3.2.5.
- Les deux fichiers `application.yml` lisent `SPRING_RABBITMQ_HOST`,
  `SPRING_RABBITMQ_PORT`, `SPRING_RABBITMQ_USER` et `SPRING_RABBITMQ_PASSWORD`.
  Les variables `RABBITMQ_HOST`, `RABBITMQ_PORT`, `RABBITMQ_USER` et
  `RABBITMQ_PASS` restent utilisables. Par défaut,
  RabbitMQ est joint sur `localhost:5672` avec `guest` / `guest`.
- [BillingService](Backend/facturation-service/src/main/java/tn/driveaway/billing/service/BillingService.java)
  enregistre un callback `afterCommit` pour les espèces et les confirmations
  Konnect. Le rejeu d’une référence en espèces réutilise le paiement existant.
  Une caution rattachée à une facture relève du flux de cautions.
- [PaiementProducer](Backend/facturation-service/src/main/java/tn/driveaway/billing/messaging/PaiementProducer.java)
  envoie le message `String` et journalise la confirmation du courtier ou
  l’échec d’acheminement. L’atelier journalise les échecs de publication
  après validation du paiement. Il ne dispose pas d’une reprise persistante.
- Le module `paiement-consumer-test` contient son application Spring Boot,
  `config/RabbitMQConfig` et `consumer/PaiementConsumer`. La configuration déclare
  `new Queue(PAIEMENT_QUEUE, true)` et le service écoute cette file avec
  `@RabbitListener`. Le module fonctionne sans port HTTP.

Le contenu publié prend le numéro généré par DriveAway.

```java
paiementProducer.envoyerNotification("Nouveau paiement effectué pour la facture N° " + numero);
```

## Compiler et démarrer sous Windows

Depuis la racine, avec Maven et Java 17. Si une instance utilise un JAR du
répertoire `target`, arrêtez cette instance avant `clean`.

```powershell
mvn clean compile
mvn clean package
```

1. Vérifier RabbitMQ dans un terminal PowerShell disposant du cookie Erlang du service.

   ```powershell
   $env:ERLANG_HOME = 'C:\Program Files\Erlang OTP'
   $ctl = 'C:\Program Files\RabbitMQ Server\rabbitmq_server-4.4.1\sbin\rabbitmqctl.bat'
   & $ctl status
   & $ctl list_queues name durable messages_ready messages_unacknowledged consumers
   ```

   L’[interface de gestion](http://localhost:15672) est accessible avec
   `guest` / `guest`. La file apparaît après la première connexion du consommateur.

2. Démarrer MySQL dans XAMPP. L’application utilise la base `driveaway` par défaut.
   Pour une démonstration isolée, créer une base de test et définir `DB_URL`,
   `DB_USER` et `DB_PASSWORD` dans le terminal du service.
3. Démarrer le consommateur dans un terminal dédié et attendre la déclaration de la file.

   ```powershell
   java -jar Backend/paiement-consumer-test/target/paiement-consumer-test-1.0.0.jar
   ```

4. Démarrer la facturation dans un autre terminal. Pour cet essai direct,
   désactiver Eureka.

   ```powershell
   $env:EUREKA_CLIENT_ENABLED = 'false'
   .\Lancer-Facturation.cmd
   ```

   Vérifier la [santé de la facturation](http://127.0.0.1:8083/actuator/health).
   Le Gateway et Angular sont facultatifs pour l’essai direct.

## Requêtes Postman

La collection [DriveAway — Atelier RabbitMQ](<DriveAway — Atelier RabbitMQ>)
est enregistrée au format YAML de Postman. Sa variable `baseUrl` pointe
par défaut vers `http://127.0.0.1:8083`.

1. Envoyer `POST /api/factures` avec
   `{"email":"atelier-rabbitmq@example.invalid","vehicule":"clio","jours":1}`.
   Réponse attendue `201`. La collection mémorise l’identifiant, le numéro et
   une référence UUID de paiement.
2. Envoyer `POST /api/factures/{{factureId}}/paiements/especes` avec
   `{"montant":10,"reference":"{{referencePaiement}}"}`. Cette écriture
   fictive de 10 TND laisse un solde de 135 TND. Le producteur confirme
   l’envoi, puis le consommateur affiche `NOUVELLE NOTIFICATION` et le numéro.
3. Consulter la facture avec `GET /api/factures/{{factureId}}`.
   La requête de refus tente 999 TND en espèces et doit obtenir `409`.

Vérifier les écritures dans la base active avec le numéro retourné par l’API.

```sql
SELECT f.numero, p.montant, p.statut, p.mode_paiement
FROM paiement p
JOIN facture f ON f.id = p.facture_id
WHERE f.numero = '<numero retourne par POST /api/factures>';
```

## Démontrer le traitement asynchrone

Dans **Queues and Streams**, relever le compteur **Ready** de `paiementQueue`.
Arrêter uniquement le consommateur avec Ctrl+C, puis créer une nouvelle facture
fictive et envoyer la requête espèces. **Ready** augmente d’un message.
Relancer le consommateur, vérifier le numéro dans sa console et observer
la diminution de **Ready** après réception.

## Résultats vérifiés

| Vérification | Résultat observé |
| --- | --- |
| Maven, Java 17 | `clean compile` et `clean package` réussis sur le réacteur complet. Surefire n’a trouvé aucun test automatisé. |
| RabbitMQ 4.4.1 | API de gestion accessible, file `paiementQueue` durable et notification confirmée par le courtier. |
| Paiements fictifs | Deux écritures MySQL distinctes de 10,00 TND, toutes deux `CONFIRME` et `ESPECES`, dans la base isolée `driveaway_rabbitmq_test_0d7567d9`. Le premier paiement a laissé un solde de 135 TND. |
| Rejeu et refus | Même référence rejouée sans nouvelle écriture. Montant supérieur au solde refusé avec HTTP 409. La file est restée vide dans les deux cas. |
| Consommateur arrêté puis relancé | `Ready` est passé de 0 à 1 pendant l’arrêt, puis à 0 après affichage de la notification. `Unacked` est revenu à 0. |

Les requêtes HTTP ont été exécutées avec PowerShell sur une instance de
vérification en port 18083. Le compteur a été lu via l’API de gestion RabbitMQ.
La collection reste à exécuter dans Postman pour la présentation.
Les commandes `rabbitmqctl status` et `list_queues` ont échoué à
l’authentification Erlang dans la session de vérification. La démonstration
ne couvre pas un paiement Konnect, l’enregistrement Eureka, le Gateway ni Angular.

Les JAR vérifiés sont dans les sous-dossiers `target` des modules sous
`target/rabbitmq-verification`. La compilation a utilisé cet emplacement
car le JAR Eureka de la racine était utilisé par une instance déjà démarrée.
