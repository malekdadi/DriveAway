# DriveAway · Intégration du front-office et du backoffice

La branche locale `front-malek` contient uniquement le dossier `src/app/facturation/`. La branche `front-universal-malek` part de cette version et propose l’intégration de toute l’interface. Les deux partent du même `main` à la révision `142914e`. Les services, leurs pages historiques et la configuration du Gateway restent inchangés.

## Socle à intégrer par Achref

1. **Thème** — `src/styles.css` définit les surfaces, les boutons, les cartes, les indicateurs et les tableaux mobiles. Utiliser `.stack` pour espacer les blocs, `.surface` pour une carte, `.actions` pour regrouper les commandes, `.badge` avec `.good` ou `.danger` pour les états et `.table-wrap` pour les listes. Chaque cellule porte un attribut `data-label` qui reprend son en-tête sur téléphone. Les variables de `.night-mode` suivent le choix déjà mémorisé. Manrope et JetBrains Mono sont fournis par npm. Le fichier Material Symbols est déjà généré. Pour ajouter une icône, mettre à jour la liste dans `tools/subset_icons.py` et relancer ce script depuis le projet Angular avec FontTools et Brotli.
2. **Navigation et session** — `src/app/app.html` conserve les six entrées de `services.ts`. `auth/auth.ts` initialise le client public Keycloak `driveaway-frontend` du domaine `driveaway` avec PKCE S256. Seul un indicateur de reconnexion est enregistré dans la session. L’intercepteur ajoute le jeton aux appels relatifs sous `/api/`. Le tiroir `notifications/` filtre les messages client par destinataire.
3. **Administration** — `app.routes.ts` protège et charge `backoffice/backoffice.ts` à la demande. Le tableau de bord interroge `/api/gateway/status` et `/api/gateway/logs` toutes les dix secondes, uniquement pendant l’affichage du premier onglet. Les autres pages se partagent avec `/backoffice?tab=facturation`, en remplaçant la valeur par le nom du domaine.
4. **Intégration** — `drive-page.html` charge les écrans métier à la demande. `workspace.ts` et `feedback.ts` partagent les états de chargement et d’erreur. Conserver le verrou npm, les styles, les ressources de police et les deux configurations de proxy avec les composants.

## Écrans par domaine

| Dossier dans src/app | Vue client | Vue d’administration |
| --- | --- | --- |
| facturation · Malek | FacturationModule reçoit l’e-mail de la session. Création, PDF, cautions, espèces, Konnect et vérification | FacturationAdmin réutilise le composant avec les indicateurs, la recherche et les modifications |
| utilisateurs · Wissal | Fiche client liée à Keycloak, captcha, permis, KYC et assistant | Recherche, vérification des permis, contrôle des expirations et gestion des comptes |
| reservations · Nouha | Estimation publique, réservation authentifiée, contrat PDF et signature par code | Confirmation, création du contrat, retards, chiffre d’affaires et transferts proposés par l’API |
| agences · Mahmoud | Filtres, points de retrait, horaires et flotte disponible. La carte trace les coordonnées GPS et les trajets du service, avec son mode OSRM ou de secours | AgencesAdmin active les formulaires existants de gestion du réseau |
| maintenance · Farah | Les visiteurs peuvent contacter une agence et les administrateurs accéder à l’atelier | Interventions, pièces à la création, immobilisation et remise en circulation |
| vehicules · Achref | Disponibilités du service et sélection éditoriale | Véhicules, catégories et images |

Le formulaire d’image utilise l’alias de proxy `/api/media-forms/{vehicules|categories}/save` vers les contrôleurs multipart existants du Gateway. Les opérations sans image gardent les DTO JSON. Angular sert désormais `/backoffice` dans Nginx. Les chemins de connexion, de ressources, de Swagger et du tableau Eureka passent par les proxys frontaux. Aucune clé de paiement ni aucun mot de passe ne sont nécessaires dans Angular.

## Lancer et vérifier

Depuis `Frontend/DriveAway` avec Node 24, après installation des dépendances sur un nouveau poste avec `npm ci`, exécuter les commandes suivantes.

```powershell
npm run build
npm test -- --watch=false
npm start
```

Utiliser [le site en développement](http://localhost:4200/) sur l’origine autorisée par le domaine Keycloak. Pour utiliser le serveur Angular et la pile Docker sur la même machine, laisser le port 4200 au serveur Angular et démarrer les services requis depuis la racine avec `docker compose up -d api-gateway agence-service vehicule-service facturation-service reservation-service utilisateur-service maintenance-service notification-service`. Pour tester le frontend Docker, libérer ce port puis lancer `docker compose up -d --build frontend` avec la pile démarrée.

Effectuer ces vérifications sur des comptes et données de test.

1. Vérifier la consultation anonyme du catalogue et des agences. Vérifier que les visiteurs et les clients ne peuvent pas ouvrir le backoffice.
2. En CLIENT, consulter le catalogue de facturation. Utiliser l’identifiant renvoyé tel que `vehicule-1`, choisir deux dates, créer la facture, récupérer le PDF et vérifier le solde. Pour tester une caution, la créer et la sélectionner sur le même écran.
3. Vérifier un encaissement sur une facture de test. Contrôler la réponse du service et les publications RabbitMQ sur `paiementQueue` et `notification.user`, puis le document du service de notification dans MongoDB. Le producteur actuel ne précise pas le destinataire de l’événement de paiement. Le consommateur applique son destinataire par défaut. Contrôler la liste globale avec ADMIN si le compte utilisé diffère.
4. En ADMIN, vérifier les indicateurs de facturation et les restrictions après paiement. Contrôler les sept onglets, les téléversements, les confirmations de réservation, la création du contrat et la levée d’une immobilisation. Vérifier le PDF du contrat et le code de signature avec le compte client concerné.

## Points à valider avant mise en production

Le filtrage de l’interface complète les contrôles serveur. Dans cette révision, les règles Java ne réservent pas explicitement la modification de facture et la confirmation de réservation à ADMIN. Le service de facturation recherche les factures par texte et les cautions ne comportent pas d’identifiant client. Faire contrôler la propriété des données et les rôles côté serveur avant d’exposer des données réelles. L’interface client filtre les factures par e-mail exact et conserve seulement les cautions créées dans la vue en cours. L’administrateur retrouve les cautions antérieures.

Les essais automatiques utilisent des réponses simulées. La validation complète avec Keycloak, Gateway, Eureka, RabbitMQ, MongoDB et le bac à sable Konnect reste à effectuer sur une pile active.
