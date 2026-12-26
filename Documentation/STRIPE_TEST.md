# DriveAway — Stripe Checkout en mode test

Les factures, cautions, PDF et écritures de paiement restent en dinars tunisiens. Le serveur calcule le solde après les opérations confirmées. Le sandbox américain de cette démonstration a refusé le TND. Le lanceur propose donc Checkout en euros à un taux de démonstration fixe de 3,50 DT pour 1 EUR. Ce taux ne correspond pas à un cours de change en temps réel. La fenêtre Règlement affiche le taux et le montant de test avant la redirection.

Pour une facture de 145 DT avec 40 DT de caution, le solde est de 105 DT. Stripe reçoit 3 000 centimes en mode EUR. En cas de fraction, on arrondit au centime inférieur pour ne jamais dépasser le solde. La session conserve le montant d’origine en DT, la devise et le montant exact transmis à Stripe. La confirmation vérifie ces valeurs avant de solder la facture en DT.

## Démarrage sur le PC Windows de cette démonstration

Le lanceur réutilise les images compilées et la configuration Compose isolée déjà installée dans Ubuntu-24.04 sous WSL. Il utilise les ports Windows 3307 pour MySQL, 5673 et 15673 pour RabbitMQ et les ports d'origine pour les autres services.

1. Dans le [Dashboard Stripe](https://dashboard.stripe.com/apikeys), sélectionner **le sandbox** et récupérer la clé secrète de test. Elle doit commencer par `sk_test_`. Aucun moyen de paiement réel n'est requis.
2. Dans PowerShell, à la racine du clone, exécuter les commandes suivantes.

```powershell
Set-Location "$HOME\DriveAway-Main"
powershell.exe -NoProfile -File .\Docker\Start-StripeTest.ps1 -Status
powershell.exe -NoProfile -File .\Docker\Start-StripeTest.ps1
```

3. Coller la clé à l'invite masquée puis valider. Le script consulte les devises du pays du compte. Il conserve le TND si le pays l’annonce ou sélectionne le mode de démonstration EUR dans le cas contraire. Il s’arrête si la devise choisie est indisponible. Pour choisir explicitement un profil de test, définir la variable STRIPE_TEST_CURRENCY avant le démarrage.
4. Le script lance Stripe CLI avec le même compte de test, récupère le secret de signature de l'écoute locale, configure Facturation et relaie les événements vers `http://127.0.0.1:8080/api/stripe/webhook`. Laisser la console ouverte. L'accès CLI du sandbox doit être autorisé dans les paramètres Stripe. Si nécessaire, vérifier les [droits de la CLI](https://dashboard.stripe.com/settings/mcp-and-cli-access).
5. Attendre l'inscription de Facturation dans [Eureka](http://localhost:8761/). Contrôler les indicateurs `stripeConfigured` et `webhookConfigured` avec `Invoke-RestMethod http://localhost:8083/api/paiements/disponibilite`. Ils indiquent la présence de la configuration. Seule une transaction de test valide le parcours complet.

## Envoi de la facture PDF après paiement

Sur ce poste, démarrer DriveAway puis ouvrir PowerShell à la racine du projet.

```powershell
powershell.exe -NoProfile -File .\Docker\Enable-InvoiceMail.ps1
```

Saisir l’adresse Gmail expéditrice et son mot de passe d’application dans la fenêtre locale. Pour un autre serveur SMTP avec STARTTLS, ajouter `-SmtpHost smtp.exemple.com -Port 587`. Le script vérifie la connexion sans envoyer de message puis relance uniquement Facturation. Les administrateurs Docker ont accès aux variables du conteneur. Le script ne crée aucun fichier de mots de passe. Si le conteneur est supprimé, relancer la configuration.

Dans **Mes factures**, le champ **E-mail du client** est modifiable. La nouvelle facture reste rattachée au compte connecté. Après confirmation du paiement intégral par Stripe, DriveAway envoie le PDF à l’adresse saisie et une copie séparée à l’adresse du compte enregistrée lors de la création. Si les adresses sont identiques, un seul message part. Les factures créées dans le backoffice et les anciennes factures conservent leur destinataire unique.

Vérifier les adresses avant de payer, en particulier avec un compte de démonstration. Une session annulée, un paiement en espèces et les anciennes factures en attente ne déclenchent aucun envoi dans Docker. **Même en mode test, les e-mails sont réels.**

Ouvrir **Détails** après quelques secondes pour consulter le résultat. Un envoi réussi signifie que le serveur SMTP a accepté le message. En cas d’échec, le paiement reste enregistré et le PDF reste téléchargeable. Ne pas payer une deuxième fois.

Pour une autre installation Compose, définir `SMTP_HOST`, `SMTP_PORT`, `SMTP_USER`, `SMTP_PASSWORD` et éventuellement `MAIL_FROM` dans l’environnement de Compose avant de créer le service. Par défaut, l’expéditeur est `SMTP_USER` et le port est 587.

## Paramètres

| Variable | Valeur attendue |
| --- | --- |
| `STRIPE_TEST_CURRENCY` | TND, EUR (3,50 DT par euro de démo) ou USD (3 DT par dollar de démo). Compose seul utilise TND par défaut |
| `STRIPE_SECRET_KEY` | Clé secrète de test du serveur, saisie masquée si absente |
| `STRIPE_PUBLISHABLE_KEY` | Clé publique de test optionnelle, préfixe `pk_test_`. La redirection hébergée fonctionne sans Stripe.js |
| `STRIPE_WEBHOOK_SECRET` | Secret de signature du point d'entrée. En local, le script obtient le secret de la CLI et le substitue à toute autre valeur |
| `STRIPE_SUCCESS_URL` | `http://localhost:4200/facturation?stripe=success` |
| `STRIPE_CANCEL_URL` | `http://localhost:4200/facturation?stripe=cancel` |

Le script accepte aussi les variables du processus ou un fichier facultatif `%USERPROFILE%\.config\driveaway\stripe-test.env` avec une variable par ligne au format `NOM=valeur`, sans guillemets. Préférer la saisie masquée afin de ne pas conserver les clés dans un fichier. La CLI installée pour ce PC est dans `%USERPROFILE%\.config\driveaway\stripe.exe`. Les administrateurs Docker ont accès aux variables du conteneur. Ne pas publier la sortie de `docker inspect` ou de `docker compose config`, ni placer de secret dans Angular, dans le dépôt ou dans la ligne de commande. Le script ne persiste aucune clé dans le profil Windows.

Sur un autre environnement avec Docker Compose, passer les variables au processus Compose, lancer `docker compose up -d --build` et configurer une écoute Stripe CLI ou un webhook HTTPS de sandbox pointant vers la Gateway. Le secret de la CLI est différent du secret du Dashboard. Utiliser une seule destination pour cette démonstration. Les URL de retour doivent conserver l'origine du frontend et les paramètres `stripe=success` et `stripe=cancel`.

## Essai avec cartes de test Stripe

1. Ouvrir [Mes factures](http://localhost:4200/facturation) et se connecter avec un compte client disposant d'un e-mail. Un administrateur peut aussi ouvrir [Facturation dans le backoffice](http://localhost:4200/backoffice?tab=facturation). Utiliser un compte et des factures dédiés à la démonstration. Les PDF, e-mails si SMTP est configuré et messages RabbitMQ restent actifs.
2. Créer une facture pour un véhicule tarifé. Pour tester la caution, la déposer avant la facture et sélectionner son numéro lors de la création. Vérifier le reste à payer.
3. Cliquer sur **Payer** ou **Encaisser**, puis sur **Payer par Stripe**. Rester dans le même onglet. Contrôler le solde en DT et le montant de démonstration annoncé. Vérifier le domaine `checkout.stripe.com`, le mode test, le montant et la devise.
4. Commencer par l'annulation depuis le lien de retour de Checkout. DriveAway demande l'expiration de la session, relit son état puis laisse le solde inchangé si elle est expirée. Fermer simplement l'onglet ne constitue pas une annulation. Relancer le paiement rouvre la même session encore active.
5. Pour le refus, utiliser `4000 0000 0000 0002`, date `12/29`, CVC `123`. Le refus doit être affiché chez Stripe. Le solde reste dû. Une carte refusée peut être remplacée sur la même session.
6. Pour le succès, saisir `4242 4242 4242 4242`, date `12/29`, CVC `123`. Utiliser une date future si cette date est passée. Après retour, vérifier le solde zéro, le PDF, la référence PaymentIntent et la notification. En cas de doute, utiliser **Vérifier mon paiement** depuis une facture ouverte.
7. Vérifier que deux clics rapprochés ne créent qu'une session ouverte, puis rejouer la vérification et contrôler qu'un seul paiement Stripe a été enregistré. Le webhook est idempotent par session et la référence PaymentIntent est unique. Il est possible de vérifier la persistance en lecture seule dans la base `driveaway`.

```sql
SELECT f.id, f.reste_a_payer, c.etat, c.devise_stripe, c.montant_stripe_minor, p.reference_transaction, p.montant, p.statut
FROM facture f LEFT JOIN stripe_checkout c ON c.facture_id = f.id
LEFT JOIN paiement p ON p.facture_id = f.id AND p.mode_paiement = 'STRIPE'
ORDER BY f.id DESC LIMIT 10;
```

## Contrat HTTP

| Méthode et chemin via le port 8080 | Comportement |
| --- | --- |
| `GET /api/paiements/disponibilite` | Indicateurs de configuration après authentification |
| `POST /api/factures/{id}/checkout` | Crée ou réutilise la session. Aucun montant n'est accepté du navigateur |
| `POST /api/factures/{id}/paiements/verifier` | Relit la session Stripe et renvoie `facture` et `etat`. Le paramètre `sessionId` est facultatif |
| `POST /api/factures/{id}/paiements/annuler?sessionId=…` | Demande l'expiration de la session associée puis synchronise |
| `POST /api/stripe/webhook` | Vérifie la signature Stripe sur le corps brut. Aucun JWT requis pour cette seule route Stripe |

Pour le paiement en ligne, le JWT doit porter le rôle administrateur ou l'e-mail de la facture. Une session ouverte bloque le règlement en espèces et la modification de la facture. Seule une session de test complète et payée, vérifiée auprès de Stripe avec la bonne facture, la bonne devise, le bon montant et une référence PaymentIntent, déclenche le paiement. Les anciens règlements en attente nécessitent un rapprochement manuel. Aucune donnée historique n'est effacée.

## Références

- [Devises Stripe et unités monétaires](https://docs.stripe.com/currencies?presentment-currency=AE)
- [Disponibilité des devises par pays](https://docs.stripe.com/api/country_specs/object)
- [Vérification des webhooks](https://docs.stripe.com/webhooks/signature)
- [Validation des paiements Checkout](https://docs.stripe.com/checkout/fulfillment)
- [Cartes de test et refus](https://docs.stripe.com/testing)
- [Logo officiel Stripe](https://stripe.com/newsroom/brand-assets)
