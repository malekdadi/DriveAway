# DriveAway Facturation

DriveAway Facturation est le microservice de facturation du projet de location de véhicules DriveAway. Il permet de créer une facture à partir d’un tarif journalier, de rattacher une caution, d’enregistrer les paiements et de produire un PDF. Un tableau de bord web permet de présenter et de tester ces fonctions directement depuis le microservice.

Le projet repose sur **Java 17**, **Maven**, **Spring Boot 3.2.5**, **Spring Cloud 2023.0.1**, **Spring JDBC**, **MySQL**, **H2**, **RabbitMQ** et **PDFBox**. Le tableau de bord utilise HTML, CSS et JavaScript. Le frontend Angular historique appartient au projet DriveAway d’origine.

## Évolution du projet

| Étape | Travail réalisé |
| --- | --- |
| 1. Création du microservice | Ajout du module Maven de facturation, du schéma SQL et des routes REST pour enregistrer et consulter les factures, les cautions et les paiements. |
| 2. Documents et règlements | Génération des factures PDF, traitement des encaissements en espèces, intégration de Konnect et envoi automatique du PDF après règlement intégral. |
| 3. Intégration DriveAway | Enregistrement du service dans Eureka sous `FACTURATION-SERVICE`, accès possible via le Gateway de l’équipe et récupération du catalogue Véhicules avec repli sur un catalogue local. |
| 4. Messagerie asynchrone | Publication d’une notification vers `paiementQueue` après validation du paiement en base. Ajout d’un consommateur de démonstration et d’un atelier Postman. |
| 5. Tableau de bord | Refonte de la page de test avec le logo, la palette et un visuel du projet DriveAway d’origine. Ajout d’une vue adaptée aux ordinateurs et aux mobiles, d’états de paiement et d’un suivi de l’envoi par e-mail. |
| 6. Aide à la saisie | Recherche des cautions disponibles par modèle, présélection d’une caution unique à la création, clarification du calcul de la durée et regroupement des fichiers du tableau de bord. |
| 7. Organisation MVC | Séparation des routes HTTP, des modèles, des règles métier et des requêtes SQL. Les intégrations externes et la configuration Spring disposent de leurs propres packages. |

Les étapes décrivent les évolutions du projet jusqu’à l’état présenté. L’historique Git et le [guide de l’atelier RabbitMQ](README-RabbitMQ.md) détaillent les intégrations.

## Pages et points d’accès

Les liens ci-dessous utilisent le port **18084**, choisi pour la démonstration locale. Le port par défaut du service est **8083**.

| Page ou point d’accès | Rôle |
| --- | --- |
| [Tableau de bord](http://127.0.0.1:18084/test-facturation.html) | Affiche le nombre de factures, le nombre de factures réglées, le total facturé et le montant restant à encaisser. |
| **Factures enregistrées** | Recherche par numéro, modèle ou e-mail. La sélection d’une facture ouvre son détail. |
| **Nouvelle facture** | Saisie du destinataire, du véhicule, de la période ou de la durée et de la caution facultative. |
| **Cautions** | Formulaire d’enregistrement et liste des cautions. Le bouton de préparation reprend la caution et le véhicule dans une nouvelle facture lorsque le véhicule a un tarif journalier. |
| **Détail de la facture** | Affiche le client, le véhicule, la période, le total, la caution, le solde et l’état d’envoi. Permet de télécharger le PDF, d’actualiser le détail et d’effectuer les opérations autorisées sur la facture. |
| **Encaissement** | Permet d’enregistrer un paiement en espèces ou d’ouvrir le paiement hébergé par Konnect si les accès sont configurés. |
| [Swagger UI](http://127.0.0.1:18084/swagger-ui.html) | Présente les routes REST, les champs des requêtes et permet de les essayer avec des données de test. |
| [OpenAPI](http://127.0.0.1:18084/v3/api-docs) | Fournit la description de l’API au format JSON. |
| [État du service](http://127.0.0.1:18084/actuator/health) | Vérifie que le service répond et indique le moteur de base de données actif. |

Les rubriques **Factures**, **Cautions** et **Encaissement** se trouvent dans la même page web.

### Règles de facturation

- **Durée.** Avec une date de départ et une date de retour, le service calcule l’écart en jours. Du 10 au 13 décembre, la durée est de 3 jours. Si les deux dates sont vides, l’utilisateur saisit directement le nombre de jours.
- **Total et solde.** Le prix de la location est le tarif journalier multiplié par la durée. Une caution rattachée et les paiements confirmés diminuent le solde. La modification et la suppression d’une facture sont disponibles avant l’enregistrement d’une opération.
- **Caution.** Le formulaire recherche les cautions encore disponibles pour le modèle choisi. Pour une nouvelle facture, une seule caution disponible est présélectionnée et peut être retirée. En présence de plusieurs cautions, l’utilisateur choisit le bon numéro. Les cautions sont associées au modèle dans la base.
- **Espèces et UUID.** La page génère l’identifiant unique du paiement. Réutiliser le même UUID et le même montant pour réessayer une requête évite un second encaissement. Un montant supérieur au solde est refusé.
- **PDF et e-mail.** Le PDF est téléchargeable depuis le détail. Une fois le solde à zéro, le service met l’envoi en file d’attente. Le tableau de bord affiche ensuite le résultat de l’envoi. SMTP doit être configuré pour expédier le PDF au destinataire.
- **Carte.** Le serveur crée une session Konnect. Le client saisit ses données sur la page de paiement hébergée. Le serveur vérifie l’état du paiement auprès de Konnect avant de modifier le solde.

## Organisation des fichiers

```text
DriveAway-Facturation/
├── pom.xml                               POM parent et liste des modules
├── Lancer-Facturation.cmd                Lanceur Windows du JAR de facturation
├── README.md                             Présentation et guide de démonstration
├── README-RabbitMQ.md                     Procédure détaillée de l’atelier
├── DriveAway — Atelier RabbitMQ/          Requêtes Postman de démonstration
└── Backend/
    ├── facturation-service/
    │   ├── pom.xml                       Dépendances du service
    │   └── src/
    │       ├── main/java/tn/driveaway/
    │       │   ├── DriveAway.java       Démarrage Spring Boot
    │       │   └── billing/
    │       │       ├── controller/      Routes HTTP de la facturation
    │       │       ├── model/           Modèles et données des requêtes
    │       │       ├── service/         Règles métier et documents
    │       │       ├── repository/      Accès JDBC et requêtes SQL
    │       │       ├── client/          Clients Konnect et Véhicules
    │       │       ├── config/          Configuration de la source de données
    │       │       └── messaging/       Publication des événements RabbitMQ
    │       ├── main/resources/
    │       │   ├── application.yml      HTTP, Eureka, RabbitMQ et Actuator
    │       │   ├── application.properties Connexion SQL, SMTP et Konnect
    │       │   ├── schema.sql            Tables de facturation
    │       │   └── static/
    │       │       ├── test-facturation.html
    │       │       └── facturation/      CSS, JavaScript, logo et visuel
    │       └── test/java/                Tests d’intégration
    └── paiement-consumer-test/
        ├── pom.xml                       Dépendances du consommateur
        └── src/main/java/tn/driveaway/paiementtest/
            ├── PaiementConsumerApplication.java
            ├── config/                  Déclaration de la file
            └── consumer/                Réception des notifications
```

La vue est servie depuis `resources/static`. Le JavaScript appelle le contrôleur REST, qui délègue les opérations aux services. Les règles et les transactions restent dans le service. Le dépôt JDBC exécute les requêtes et reconstruit les modèles à partir des résultats SQL.

| Fichier Java | Responsabilité |
| --- | --- |
| `DriveAway.java` et `BillingDataSource.java` | Démarrage Spring Boot, connexion à MySQL et repli vers H2 en mémoire si MySQL est inaccessible. |
| `BillingController.java` | Routes REST des factures, statistiques, cautions, paiements, PDF et webhook. |
| `BillingService.java` | Calcul des montants, contrôles métier et délimitation des transactions. |
| `BillingRepository.java` | Requêtes JDBC, verrous SQL et conversion des lignes en modèles. |
| `VehicleCatalogue.java`, `VehiculeClient.java` et `VehiculeClientFallback.java` | Catalogue distant, tarifs locaux et repli quand le service Véhicules est indisponible. |
| `InvoiceDocuments.java` | Génération du PDF et traitement périodique des e-mails en attente. |
| `KonnectClient.java` | Création des sessions de paiement et vérification de leur état via Konnect. |
| `PaiementProducer.java`, `RabbitMQConfig.java` et `PaiementConsumer.java` | Publication après validation de la transaction, déclaration de la file durable et réception des notifications. |

Le schéma SQL comprend cinq tables. `facture` conserve le destinataire et les montants, `facture_location` conserve les dates, `paiement` enregistre les opérations et leurs références, `caution_avance` conserve les cautions disponibles ou rattachées, et `caution` conserve le détail du dépôt rattaché.

## Démarrer la démonstration

Prérequis pour l’essai local complet : Java 17 et Maven accessibles dans le terminal, MySQL disponible et RabbitMQ démarré pour l’atelier de notifications. Créer la base `driveaway` avant le premier démarrage si elle n’existe pas. Au démarrage, Spring initialise les tables manquantes à partir de `schema.sql`.

Depuis la racine du projet, arrêter les instances utilisant les JAR dans les dossiers `target` avant de relancer une compilation propre.

```powershell
mvn clean package
```

Dans un premier terminal, démarrer le consommateur RabbitMQ. Il se connecte au courtier sur le port 5672 par défaut et fonctionne sans port HTTP.

```powershell
java -jar Backend/paiement-consumer-test/target/paiement-consumer-test-1.0.0.jar
```

Dans un second terminal, démarrer la facturation en mode local.

```powershell
$env:PORT = '18084'
$env:SERVER_ADDRESS = '127.0.0.1'
$env:EUREKA_CLIENT_ENABLED = 'false'
.\Lancer-Facturation.cmd
```

La connexion locale par défaut cible `jdbc:mysql://127.0.0.1:3306/driveaway`. Pour utiliser une base dédiée à la présentation, définir `DB_URL`, `DB_USER` et `DB_PASSWORD` dans le terminal avant le lancement. En cas de repli vers H2, les écritures restent en mémoire jusqu’à l’arrêt du service. Le point d’accès Actuator indique la base utilisée.

Pour la chaîne d’équipe, le service peut s’enregistrer dans Eureka sous `FACTURATION-SERVICE`. Les variables `EUREKA_SERVER_URL`, `EUREKA_INSTANCE_IP` et `PORT` règlent cette intégration. Le Gateway et Eureka sont gérés dans le projet d’équipe. Avec la route de découverte activée, le tableau de bord est servi sur `/facturation-service/test-facturation.html` via le Gateway. Le catalogue peut utiliser le service Véhicules découvert par Eureka. Les modèles qui disposent d’un tarif journalier local sont facturables.

## Scénario de présentation

1. Ouvrir le tableau de bord et vérifier l’état du service avec Actuator.
2. Enregistrer une caution fictive pour un véhicule tarifé. Créer une facture de test pour ce modèle avec une adresse de démonstration et observer la sélection de la caution.
3. Renseigner la durée, créer la facture, puis vérifier le total et le solde. Télécharger le PDF.
4. Enregistrer un montant fictif en espèces sur cette facture de test. Vérifier la diminution du solde et la notification dans la console du consommateur RabbitMQ.
5. Enregistrer le dernier règlement et vérifier le passage à « Réglée ». Le suivi de l’e-mail apparaît dans le détail. Avec un serveur SMTP configuré, la facture PDF est jointe au message.
6. Pour montrer la carte, utiliser le compte Konnect Sandbox et les moyens de paiement de test documentés par Konnect.

## Vérifications et état de l’intégration

| Élément | Résultat |
| --- | --- |
| Tests d’intégration Maven | Quatre scénarios couvrent OpenAPI et Swagger UI, la tarification avec un catalogue Véhicules simulé, le repli sur le catalogue local et le règlement d’une facture avec caution et paiement rejoué. |
| Tableau de bord | Ouverture et affichage vérifiés dans Chrome sur ordinateur et mobile. Sélection des cautions testée avec zéro, une ou plusieurs cautions disponibles. |
| Factures, cautions et espèces | Création, recherche, modification, suppression, rattachement d’une caution, règlement et rejeu d’un paiement vérifiés avec des données isolées. |
| PDF, e-mail et RabbitMQ | Génération du PDF, réception d’un e-mail avec PDF joint par un serveur SMTP de test et confirmation de publication RabbitMQ observées. |
| Services externes | L’instance locale utilise MySQL. Les accès SMTP réels et Konnect restent à fournir pour tester l’envoi à une boîte réelle et le paiement par carte de bout en bout. |

## Activer les e-mails et le paiement par carte en local

Pour Gmail, activer la validation en deux étapes et générer un
[mot de passe d'application Google](https://support.google.com/accounts/answer/185833).
Depuis PowerShell, dans la racine du projet, préparer la session de lancement.
Les invites de saisie masquent les secrets.

```powershell
$env:SMTP_HOST = 'smtp.gmail.com'
$env:SMTP_PORT = '587'
$env:SMTP_USER = Read-Host 'Adresse Gmail expéditrice'
$env:SMTP_PASSWORD = ([System.Net.NetworkCredential]::new('', (Read-Host 'Mot de passe d’application Gmail' -AsSecureString))).Password
$env:SMTP_AUTH = 'true'
$env:SMTP_STARTTLS = 'true'
$env:MAIL_FROM = $env:SMTP_USER
```

Pour tester le paiement par carte, utiliser la clé API et l'identifiant du
portefeuille du [dashboard Konnect Sandbox](https://dashboard.sandbox.konnect.network).
Faire pointer le webhook HTTPS vers la route `/api/konnect/webhook` du service,
via une adresse accessible depuis Konnect. L'adresse locale `127.0.0.1`
est accessible uniquement depuis ce PC.

```powershell
$env:KONNECT_API_URL = 'https://api.sandbox.konnect.network/api/v2'
$env:KONNECT_API_KEY = ([System.Net.NetworkCredential]::new('', (Read-Host 'Clé API Konnect' -AsSecureString))).Password
$env:KONNECT_WALLET_ID = Read-Host 'Identifiant du portefeuille Konnect'
$env:KONNECT_WEBHOOK_URL = Read-Host 'URL HTTPS du webhook'
```

Pour encaisser de vrais paiements, utiliser le portefeuille et la clé du
compte de production validé, ainsi que `https://api.konnect.network/api/v2`.
[Environnements Konnect](https://docs.konnect.network/docs/en/overview/environments)

Arrêter l'instance qui écoute sur le port 18084, puis démarrer le service
depuis la même session PowerShell pour lui transmettre ces variables.

```powershell
$env:PORT = '18084'
$env:SERVER_ADDRESS = '127.0.0.1'
$env:EUREKA_CLIENT_ENABLED = 'false'
.\Lancer-Facturation.cmd
```

Dans la page de facturation, utiliser « Créer le lien Konnect », puis
« Ouvrir Konnect ». « Vérifier Konnect » permet de contrôler le statut
depuis la facture. Le service envoie le PDF à l'adresse de la facture
quand son solde est à zéro. Les factures déjà « En file d'envoi » sont
reprises au démarrage après configuration de SMTP.
