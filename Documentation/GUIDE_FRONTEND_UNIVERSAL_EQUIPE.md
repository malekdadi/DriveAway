# DriveAway — Guide Équipe : Connexion Angular Front-Office + Backoffice Universel

## 1. Architecture UI Finale
On supprime de la démo toutes les pages HTML de test isolées (`test-facturation.html`, backoffices Thymeleaf individuels, page statique Gateway) pour ne garder que **3 interfaces officielles** :
1. **Front-Office Angular (`http://localhost:4200`)** — catalogue public + espace client authentifié (`CLIENT` / `ADMIN`).
2. **Backoffice Universel Angular (`http://localhost:4200/backoffice`)** — protégé par **Keycloak (`ADMIN` uniquement)**, regroupant l'administration de tous les microservices + le monitor **API Gateway & Eureka Live**.
3. **Swagger Unifié (`http://localhost:8080/swagger-ui.html`)** — documentation et tests API techniques.

---

## 2. Commandes de Démarrage (Identiques pour Tous)

1. Récupérer `main` et lancer tous les conteneurs backend (avec MySQL, MongoDB, RabbitMQ, Keycloak, Eureka, Gateway) :
   ```powershell
   git checkout main
   git pull origin main
   docker compose up -d
   ```
2. Lancer Angular en mode développement (`http://localhost:4200`) :
   ```powershell
   cd Frontend\DriveAway
   npm install
   npm start
   ```
   - `Frontend/DriveAway/proxy.conf.json` transfère déjà `/api/**` vers `http://127.0.0.1:8080`.
   - Comptes Keycloak prêts pour vos tests :
     - **Admin :** `admin` / `admin123` (rôle `ADMIN`)
     - **Client :** `client` / `client123` (rôle `CLIENT`)
     - **Realm :** `driveaway` sur `http://localhost:8089` · **Client Angular :** `driveaway-frontend` (public, PKCE `S256`).
3. **Règle d'organisation Git :** Créez chacun votre dossier `Frontend/DriveAway/src/app/<module>/` (modèle de référence : `src/app/agences/agence-api.service.ts`) sans modifier les fichiers backend sauf bug confirmé.

---

## 3. Ce Que Chacun Doit Faire (À Copier-Coller par Personne)

### Achref — Socle Auth Keycloak + Backoffice Universel + Gateway Live + Flotte (`src/app/auth/`, `src/app/backoffice/`, `src/app/vehicules/`)
1. **Authentification Keycloak partagée (`src/app/auth/`) :**
   - Installer `keycloak-js` (`npm install keycloak-js`) ou utiliser le flux OIDC PKCE `S256` sur `http://localhost:8089/realms/driveaway` (`clientId: "driveaway-frontend"`).
   - Fournir un `AuthService` (`login()`, `logout()`, `token()`, `hasRole('ADMIN')`, `hasRole('CLIENT')`, `username()`).
   - Ajouter un `HttpInterceptor` fonctionnel dans `src/app/app.config.ts` (`provideHttpClient(withInterceptors([authInterceptor]))`) qui ajoute `Authorization: Bearer <token>` sur `/api/**`.
   - Ajouter un bouton **Connexion / Déconnexion** + badge rôle dans `src/app/app.html`.
   - Créer `adminGuard` sur la route `/backoffice` (`src/app/app.routes.ts`).
2. **Coquille `/backoffice` + API Gateway & Eureka Live :**
   - Créer `BackofficeComponent` avec onglets : *Gateway Live*, *Véhicules & Catégories*, *Agences*, *Utilisateurs*, *Réservations*, *Facturation*, *Maintenance*.
   - Onglet **Gateway Live** (`ADMIN` only) :
     - `GET /api/gateway/status` -> `{ servicesCount, services, totalLogs, timestamp }`
     - `GET /api/gateway/logs` -> flux temps réel des requêtes interceptées par la Gateway.
3. **Module Véhicules & Catégories (`src/app/vehicules/`) :**
   - Front-Office (`drive-page.ts` / `drive-page.html`) : remplacer le tableau statique `vehicles` par `GET /api/vehicules` et `GET /api/categories` (publics).
   - Champs `VehiculeResponse` : `idVehicule`, `immatriculation`, `marque`, `modele`, `annee`, `kilometrage`, `statut`, `images`, `categorie`.
   - Onglet Backoffice (`ADMIN`) : `POST/PUT/DELETE /api/vehicules`, `POST/PUT/DELETE /api/categories`, upload photo.
4. **Cloche Notifications (Header commun) :**
   - `GET /api/notifications` (JWT `CLIENT` ou `ADMIN`) + `PATCH /api/notifications/{id}/lue` pour marquer comme lue (MongoDB via `notification-service`).

---

### Wissal — Utilisateurs, Profils, KYC, Captcha & Chatbot (`src/app/utilisateurs/`)
1. **Attention Auth :** Garder votre gestion User/Profil Spring Boot séparée de Keycloak (ne pas remplacer vos formulaires par la page login Keycloak). Note : dans la Gateway, `/api/users/**` et `/api/profils/**` exigent que l'utilisateur soit connecté (`CLIENT` ou `ADMIN`).
2. **Front-Office (`/utilisateurs`) :**
   - Créer `UserApiService` appelant :
     - Création / profil utilisateur : `POST /api/users` (`nom`, `prenom`, `email`, `telephone`, `adresse`, `role`), `GET /api/profils/user/{userId}`, `PUT /api/profils/{id}`
     - Validation permis / éligibilité / KYC : `GET /api/profils/{id}/permis-valide`, `POST /api/profils/{id}/verifier-kyc`, `GET /api/profils/user/{userId}/eligibilite-location`
     - Captcha : `GET /api/users/captcha/generate`, `POST /api/users/captcha/verify` (`{ captchaId, answer }`)
     - Chatbot : `POST /api/users/chatbot/ask` (`{ userId, message }`)
3. **Onglet Backoffice `/backoffice` (`ADMIN`) :**
   - Tableau / recherche : `GET /api/users`, `GET /api/users/search?nom=...&email=...`
   - Actions Admin (`ADMIN` uniquement dans la Gateway) :
     - Bloquer : `PUT /api/users/{id}/bloquer`
     - Activer : `PUT /api/users/{id}/activer`
     - Supprimer : `DELETE /api/users/{id}`
     - Contrôle expirations permis : `POST /api/profils/controler-expirations?joursAlerte=30`

---

### Nouha — Réservations, Contrats PDF, Signature OTP & Flotte (`src/app/reservations/`)
1. **Front-Office (`/reservations`, requiert JWT `CLIENT` ou `ADMIN`) :**
   - Remplacer `demoBooking` dans `drive-page.ts` par `ReservationApiService` :
     - Créer une réservation : `POST /api/reservations`
       Payload exact (`ReservationRequest`) : `{ clientId, vehiculeId, agenceRetraitId, agenceRetourId, dateDebut, dateFin, prixJournalier }`
       Réponse (`ReservationResponse`) : `idReservation`, `statut`, `montantEstime`, `fraisAllerSimple`, `montantOptions`, etc.
     - Vérifier disponibilité : `GET /api/reservations/disponibilite?vehiculeId=...&dateDebut=...&dateFin=...`
     - Historique & en cours : `GET /api/reservations?clientId=...`, `GET /api/reservations/client/{clientId}/en-cours`
     - Annuler / prolonger : `PATCH /api/reservations/{id}/annulation`, `PATCH /api/reservations/{id}/prolongation`
     - Liste d'attente (`/api/reservations/attente/**`), Options (`/api/reservations/options/**`), Signature OTP & PDF contrats (`/api/reservations/contrats/**`).
2. **Onglet Backoffice `/backoffice` (`ADMIN`) :**
   - Confirmer / supprimer réservations : `PATCH /api/reservations/{id}/confirmation`, `DELETE /api/reservations/{id}`
   - KPIs Admin (`ADMIN` only dans Gateway) :
     - `GET /api/reservations/contrats/en-retard`
     - `GET /api/reservations/contrats/chiffre-affaires`
   - Rééquilibrage flotte & transferts : `GET /api/reservations/flotte/agences`, `GET /api/reservations/flotte/transferts`, `GET /api/reservations/statistiques/**`.

---

### Malek — Facturation, Cautions & Paiements Konnect/Espèces (`src/app/facturation/`)
1. **Nettoyage :** On n'utilise plus `test-facturation.html` dans la démo — toute l'interface est intégrée dans Angular.
2. **Front-Office (`/facturation`, requiert JWT `CLIENT` ou `ADMIN`) :**
   - Créer `FacturationApiService` appelant :
     - Catalogue véhicules (via OpenFeign `facturation -> vehicule`) : `GET /api/factures/vehicules` (renvoie `id` sous forme `"vehicule-1"`, `modele`, `prix`)
     - Créer une facture : `POST /api/factures`
       Payload exact (`Input`) : `{ email, vehicule: "vehicule-1", jours, depart, retour, cautionId }`
       Réponse (`Invoice`) : `id`, `numero`, `email`, `modele`, `jours`, `prix`, `total`, `solde`, `emailStatut`, `caution`, `depart`, `retour`.
     - Lister / consulter : `GET /api/factures?q=...`, `GET /api/factures/{id}`
     - Télécharger PDF : `GET /api/factures/{id}/pdf` (`responseType: 'blob'`)
     - Payer en ligne (Konnect) : `POST /api/factures/{id}/checkout`
     - Payer en espèces : `POST /api/factures/{id}/paiements/especes`
     - Cautions : `GET /api/cautions`, `POST /api/cautions`
3. **Onglet Backoffice `/backoffice` (`ADMIN`) :**
   - Statistiques (`ADMIN` only dans Gateway) : `GET /api/factures/stats`
   - Modifier / supprimer une facture : `PUT /api/factures/{id}`, `DELETE /api/factures/{id}` (`ADMIN` only).

---

### Mahmoud — Agences & Points de Retrait (`src/app/agences/`)
1. **Déjà avancé :** `Frontend/DriveAway/src/app/agences/agence-api.service.ts` appelle déjà `/api/agences` !
2. **Ce qu'il reste à ajuster pour le Backoffice Universel :**
   - **Front-Office (`/agences`) :** garder uniquement la consultation publique (`GET /api/agences`, filtres, horaires, carte, et véhicules disponibles `GET /api/agences/{id}/vehicules-disponibles` via OpenFeign).
   - **Onglet Backoffice `/backoffice` (`ADMIN`) :** déplacer/exposer les formulaires admin d'écriture (`POST/PUT/DELETE /api/agences/**` et points de retrait) dans l'onglet *Agences* du Backoffice Universel `/backoffice`, car la Gateway bloque ces routes sans token `ADMIN`.

---

### Farah — Maintenance & Immobilisations (`src/app/maintenance/`)
1. **Règle RBAC stricte :** Dans la Gateway, **tout** `/api/maintenance/**` est réservé au rôle **`ADMIN`**.
2. **Front-Office :** supprimer ou remplacer le formulaire de simulation dans `drive-page.html` par un message redirigeant les administrateurs vers `/backoffice`.
3. **Onglet Backoffice `/backoffice` (`ADMIN`) :**
   - Créer `MaintenanceApiService` appelant :
     - Interventions : `GET /api/maintenance/interventions`, `POST /api/maintenance/interventions` (`{ vehiculeId, type, statut, kilometrage, garageNom, pieces }`), `PUT/PATCH/DELETE`
     - Immobilisations : `GET /api/maintenance/immobilisations`, `POST /api/maintenance/immobilisations` (`{ vehiculeId, motif, dateFinPrevue }`)
     - Bouton **Lever l'immobilisation** : `PATCH /api/maintenance/immobilisations/{id}/lever` (publie automatiquement sur RabbitMQ `notification.user` -> `notification-service` -> MongoDB !).

---

## 4. Validation Finale Conteneurisée
Une fois que vos écrans fonctionnent sur `npm start` (`:4200`), reconstruisez l'image Docker Frontend pour vérifier la version finale complète :
```powershell
docker compose up -d --build frontend
```
Puis testez sur `http://localhost:4200` (en passant cette fois par Nginx -> `api-gateway:8080`).
