# DriveAway Facturation

Le service Spring Boot gère la facturation et les règlements. Les écrans sont dans le [module Angular](../../Frontend/DriveAway/src/app/facturation).

## Démarrer et tester

Depuis la racine du dépôt, lancer les tests avec Java 17 et Maven. Ils utilisent H2 et des intégrations externes simulées.

```powershell
mvn -f Backend/facturation-service/pom.xml test
```

Pour ouvrir la plateforme, lancer `docker compose up -d --build` comme indiqué dans le [guide du projet](../../README.md). Les clés Stripe et les accès SMTP sont facultatifs pour démarrer. Sans eux, les factures, les PDF, les cautions et les espèces restent disponibles.

| Page | Usage |
| --- | --- |
| [Mes factures](http://localhost:4200/facturation) | Créer une facture et suivre son règlement. |
| [Backoffice](http://localhost:4200/backoffice?tab=facturation) | Gérer les factures et consulter les indicateurs. |
| [Swagger UI](http://localhost:8083/swagger-ui.html) | Présente les routes REST, les champs des requêtes et permet de les essayer avec des données de test. |
| [OpenAPI](http://localhost:8083/v3/api-docs) | Fournit la description de l’API au format JSON. |
| [État du service](http://localhost:8083/actuator/health) | Vérifie que le service répond et indique le moteur de base de données actif. |

Les rubriques **Factures**, **Cautions** et **Encaissement** se trouvent dans la même page web.

### Règles de facturation

- **Durée.** Avec une date de départ et une date de retour, le service calcule l’écart en jours. Du 10 au 13 décembre, la durée est de 3 jours. Si les deux dates sont vides, l’utilisateur saisit directement le nombre de jours.
- **Total et solde.** Le prix de la location est le tarif journalier multiplié par la durée. Une caution rattachée et les paiements confirmés diminuent le solde. La modification et la suppression d’une facture sont disponibles avant l’enregistrement d’une opération.
- **Caution.** Le client peut rattacher une avance pour le même modèle dans la limite du montant de la facture.
- **Espèces et UUID.** La page génère l’identifiant unique du paiement. Réutiliser le même UUID et le même montant pour réessayer une requête évite un second encaissement. Un montant supérieur au solde est refusé.
- **Carte.** Le serveur vérifie la session auprès de Stripe avant de modifier le solde. Le retour navigateur et le webhook signé utilisent le même contrôle pour éviter les doublons.
- **Accès.** Les nouvelles factures de l’espace client appartiennent au compte Keycloak connecté. Les anciennes factures et celles créées dans le backoffice restent accessibles au client identifié par son adresse de facturation.
- **PDF.** Avec Docker et SMTP actif, après règlement intégral par Stripe, le client reçoit le PDF à l’adresse saisie. Une copie séparée part à l’adresse du compte créateur si elle est différente. Le détail affiche les échecs éventuels. Un échec ne modifie pas le solde.
- **Notifications.** Consulter le [guide RabbitMQ](README-RabbitMQ.md) et le [guide Stripe et SMTP](../../Documentation/STRIPE_TEST.md). Les e-mails envoyés en mode test sont réels.

## Organisation du service

| Fichier Java | Responsabilité |
| --- | --- |
| `DriveAway.java` et `BillingDataSource.java` | Démarrage Spring Boot, connexion à MySQL et repli vers H2 en mémoire si MySQL est inaccessible et que la clé Stripe est absente. |
| `BillingController.java` | Routes REST des factures, statistiques, cautions, paiements, PDF et webhook. |
| `BillingService.java` | Calcul des montants, contrôles métier et délimitation des transactions. |
| `BillingRepository.java` | Requêtes JDBC, verrous SQL et conversion des lignes en modèles. |
| `VehicleCatalogue.java`, `VehiculeClient.java` et `VehiculeClientFallback.java` | Catalogue distant, tarifs locaux et repli quand le service Véhicules est indisponible. |
| `InvoiceDocuments.java` | Génération du PDF et traitement périodique des e-mails en attente. |
| `StripePaymentService.java` | Création des sessions de paiement et vérification de leur état via Stripe. |
| `PaiementProducer.java`, `RabbitMQConfig.java` et `PaiementConsumer.java` | Publication après validation de la transaction, déclaration de la file durable et réception des notifications. |

Le schéma SQL comprend six tables. `stripe_checkout` enregistre la session Stripe et son état. `facture` conserve le destinataire et les montants, `facture_location` conserve les dates, `paiement` enregistre les opérations et leurs références, `caution_avance` conserve les cautions disponibles ou rattachées, et `caution` conserve le détail du dépôt rattaché.
