# DriveAway — Guide Complet Équipe (Du Pull jusqu'au Test Final sur Chaque PC)

## Comment on travaille tous ensemble (Workflow Git)
1. **Chacun sur son PC :** vous partez de `main` propre, vous lancez Docker + Angular en local, vous créez **votre branche (`front-<prenom>`)** et **votre dossier** dans `Frontend/DriveAway/src/app/<votre-module>/`.
2. **Chacun teste ses écrans localement** sur `http://localhost:4200` contre les conteneurs Docker.
3. **Chacun pousse sa branche** (`git push -u origin front-<prenom>`).
4. **Fusion finale sur `main` (Achref) :** une fois toutes les branches prêtes, Achref assemble la coquille `/backoffice` + tous vos onglets sur `main`, reconstruit `frontend` dans Docker, et on re-vérifie tout ensemble !

---

## Partie A — Lancement du Projet sur Votre PC (À Faire par TOUS)

### 0. Pré-requis sur Windows
- **Docker Desktop** installé et démarré (**Engine running** en vert).
- **Node.js (v20+ / v24)** et **Git** installés.
- **Libérer les ports avant Docker :** fermez IntelliJ/Spring Boot, XAMPP/MySQL (`3306`/`3307`), MongoDB local (`27017`), Keycloak `.cmd` (`8089`), et arrêtez RabbitMQ Windows en PowerShell Admin si actif :
  ```powershell
  Stop-Service RabbitMQ
  ```

### 1. Récupérer `main` proprement (**NE PAS FAIRE `git pull`**)
L'historique de `main` vient d'être nettoyé. Exécutez exactement ces 3 lignes :
```powershell
git fetch origin
git checkout main
git reset --hard origin/main
```

### 2. Lancer tout le Backend & l'Infra dans Docker
Depuis la racine du dépôt `DriveAway` :
```powershell
docker compose up -d
```
Attendez ~60–90 secondes, puis vérifiez :
```powershell
docker ps --format "table {{.Names}}\t{{.Status}}"
```
- Les 14 conteneurs doivent être **Up** (et `healthy` pour Eureka, Gateway, MySQL, MongoDB, RabbitMQ et les microservices).
- Vérifiez Eureka dans votre navigateur : **`http://localhost:8761`** -> les **8 services** doivent afficher **UP**.
- Swagger Unifié : **`http://localhost:8080/swagger-ui.html`**.
- Keycloak (`http://localhost:8089`, `admin`/`admin`, realm `driveaway`) a déjà :
  - Utilisateur Admin : **`admin` / `admin123`** (rôle `ADMIN`)
  - Utilisateur Client : **`client` / `client123`** (rôle `CLIENT`)

### 3. Lancer le Front-End Angular en Mode Développement
Dans un second terminal :
```powershell
cd Frontend\DriveAway
npm install
npm start
```
Ouvrez **`http://localhost:4200`**.
- `proxy.conf.json` transfère automatiquement `/api/**` vers `http://127.0.0.1:8080` (votre API Gateway Docker).
- **Architecture UI finale :** Front-Office client sur `:4200` + **Backoffice Universel Admin** sur `:4200/backoffice` (`ADMIN` uniquement) + **Swagger Unifié** (`:8080/swagger-ui.html`). On ne garde plus les pages HTML de test (`test-facturation.html`, backoffices Thymeleaf individuels, etc.).

---

## Partie B — Guide Individuel Étape par Étape (Du Dossier au Push)

> **Règle d'or anti-conflit :** ne modifiez pas les fichiers Backend Java/Python ni les dossiers Angular de vos coéquipiers. Si le socle `auth` (intercepteur Keycloak d'Achref) n'est pas encore sur `main` pendant que vous codez, vous pouvez tester vos appels protégés soit en attendant son socle, soit avec un token Bearer temporaire dans un service/header de dev (à retirer avant votre push final).

---

### 1. Wissal (`utilisateur-service :8081` — Dossier `src/app/utilisateurs/`)

1. **Créer ta branche et ton dossier :**
   ```powershell
   git checkout -b front-wissal
   mkdir Frontend\DriveAway\src\app\utilisateurs
   ```
2. **Créer tes fichiers dans `Frontend/DriveAway/src/app/utilisateurs/` :**
   - `utilisateur.models.ts` : `User` (`idUser`, `nom`, `prenom`, `email`, `telephone`, `adresse`, `dateInscription`, `statut`, `role`), `Profil`, `CaptchaChallengeResponse`, `ChatbotResponse`, `EligibiliteLocationResponse`.
   - `utilisateur-api.service.ts` (`HttpClient`, base `/api/users` et `/api/profils`) :
     - **Users :** `GET /api/users`, `GET /api/users/{id}`, `GET /api/users/search?nom=&email=`, `POST /api/users`, `PUT /api/users/{id}`, `DELETE /api/users/{id}` (`ADMIN`), `PUT /api/users/{id}/bloquer` (`ADMIN`), `PUT /api/users/{id}/activer` (`ADMIN`)
     - **Profils & KYC :** `GET /api/profils/user/{userId}`, `POST /api/profils`, `PUT /api/profils/{id}`, `GET /api/profils/{id}/permis-valide`, `POST /api/profils/{id}/verifier-kyc`, `GET /api/profils/user/{userId}/eligibilite-location`, `POST /api/profils/controler-expirations?joursAlerte=30`
     - **Captcha & Chatbot :** `GET /api/users/captcha/generate`, `POST /api/users/captcha/verify`, `POST /api/users/chatbot/ask` (`{ userId, message }`)
   - `utilisateurs-module.ts` & `.html` : composant Front-Office (formulaire compte/profil Spring Boot — *sans Keycloak signup/login*, plus captcha + vérification permis + chatbot).
   - `utilisateurs-admin.ts` & `.html` : composant Admin pour l'onglet *Utilisateurs* du `/backoffice` (liste, recherche, **Bloquer**, **Activer**, **Supprimer**, contrôle expirations).
3. **Tester sur ton PC (`http://localhost:4200`) :**
   - Avec `F12 -> Network`, vérifie que `POST /api/users`, `GET /api/users/captcha/generate` et `POST /api/users/chatbot/ask` renvoient **200/201**.
   - Avec un token `ADMIN`, vérifie `PUT /api/users/{id}/bloquer` et `activer`.
4. **Push ta branche :**
   ```powershell
   git add Frontend/DriveAway/src/app/utilisateurs
   git commit -m "feat(front-wissal): add user, profile, captcha and chatbot Angular module"
   git push -u origin front-wissal
   ```

---

### 2. Nouha (`reservation-service :8082` — Dossier `src/app/reservations/`)

1. **Créer ta branche et ton dossier :**
   ```powershell
   git checkout -b front-nouha
   mkdir Frontend\DriveAway\src\app\reservations
   ```
2. **Créer tes fichiers dans `Frontend/DriveAway/src/app/reservations/` :**
   - `reservation.models.ts` : `ReservationRequest` (`clientId`, `vehiculeId`, `agenceRetraitId`, `agenceRetourId`, `dateDebut`, `dateFin`, `prixJournalier`), `ReservationResponse` (`idReservation`, `statut`, `montantEstime`, `fraisAllerSimple`, `montantOptions`, `fraisAnnulation`).
   - `reservation-api.service.ts` (`HttpClient`, base `/api/reservations`) :
     - **Client :** `POST /api/reservations`, `GET /api/reservations?clientId=`, `GET /api/reservations/client/{clientId}/en-cours`, `GET /api/reservations/disponibilite?vehiculeId=&dateDebut=&dateFin=`, `PATCH /api/reservations/{id}/annulation`, `PATCH /api/reservations/{id}/prolongation`, `/api/reservations/attente/**`, `/api/reservations/options/**`, `/api/reservations/contrats/**` (OTP + téléchargement PDF en `blob`).
     - **Admin (`ADMIN` only dans Gateway) :** `PATCH /api/reservations/{id}/confirmation`, `DELETE /api/reservations/{id}`, `GET /api/reservations/contrats/en-retard`, `GET /api/reservations/contrats/chiffre-affaires`, `GET /api/reservations/flotte/agences`, `GET /api/reservations/flotte/transferts`, `GET /api/reservations/statistiques/**`.
   - `reservations-module.ts` & `.html` : composant Front-Office (remplace la réservation statique : choix véhicule/agence, calcul dates, création réelle dans MySQL `reservation_db`, PDF & OTP).
   - `reservations-admin.ts` & `.html` : composant Admin pour `/backoffice` (confirmations, retards, CA, rééquilibrage flotte).
3. **Tester sur ton PC (`http://localhost:4200`) :**
   - Crée d'abord un user ou vérifie un `clientId` existant dans `utilisateur-service`, puis crée une réservation (`vehiculeId: 1`, `agenceRetraitId: 1`).
   - Vérifie dans `Network` que `POST /api/reservations` renvoie **201** avec `idReservation` et `montantEstime`.
   - Vérifie les stats et retards dans ton composant Admin.
4. **Push ta branche :**
   ```powershell
   git add Frontend/DriveAway/src/app/reservations
   git commit -m "feat(front-nouha): add reservations, contracts, OTP and fleet admin Angular module"
   git push -u origin front-nouha
   ```

---

### 3. Malek (`facturation-service :8083` — Dossier `src/app/facturation/`)

1. **Créer ta branche et ton dossier :**
   ```powershell
   git checkout -b front-malek
   mkdir Frontend\DriveAway\src\app\facturation
   ```
2. **Créer tes fichiers dans `Frontend/DriveAway/src/app/facturation/` :**
   *(On remplace complètement `test-facturation.html` dans la démo finale par ces composants Angular.)*
   - `facturation.models.ts` :
     - `FactureInput` : `{ email, vehicule, jours?, depart?, retour?, cautionId? }` *(attention : `vehicule` prend la chaîne `"vehicule-1"` retournée par `/api/factures/vehicules` !)*
     - `Invoice` : `{ id, numero, email, modele, date, jours, prix, total, solde, emailStatut, caution, cautionId, operations, depart, retour }`
   - `facturation-api.service.ts` (`HttpClient`) :
     - `GET /api/factures/vehicules` (via OpenFeign `facturation -> vehicule`)
     - `GET /api/factures?q=`, `GET /api/factures/{id}`, `POST /api/factures`
     - `GET /api/factures/{id}/pdf` (`responseType: 'blob'`)
     - `POST /api/factures/{id}/checkout` (Konnect) | `POST /api/factures/{id}/paiements/especes`
     - `GET /api/cautions`, `POST /api/cautions`
     - **Admin (`ADMIN` only dans Gateway) :** `GET /api/factures/stats`, `PUT /api/factures/{id}`, `DELETE /api/factures/{id}`.
   - `facturation-module.ts` & `.html` : vue Front-Office (mes factures, création, téléchargement PDF, paiement espèces/Konnect, cautions).
   - `facturation-admin.ts` & `.html` : onglet Admin `/backoffice` (statistiques + CRUD complet).
3. **Tester sur ton PC (`http://localhost:4200`) :**
   - Vérifie `GET /api/factures/vehicules` -> 7 véhicules affichés.
   - Crée une facture (`vehicule: "vehicule-1"`, `depart`, `retour`), télécharge son PDF et teste un paiement espèces -> vérifie **200/201** et l'envoi RabbitMQ vers MongoDB.
4. **Push ta branche :**
   ```powershell
   git add Frontend/DriveAway/src/app/facturation
   git commit -m "feat(front-malek): add billing, PDF, cautions and payments Angular module"
   git push -u origin front-malek
   ```

---

### 4. Mahmoud (`agence-service :8085` — Dossier `src/app/agences/`)

1. **Créer ta branche :**
   ```powershell
   git checkout -b front-mahmoud
   ```
2. **Mettre à jour `Frontend/DriveAway/src/app/agences/` :**
   Ton `agence-api.service.ts` fonctionne déjà ! Il reste à le découper proprement pour le Backoffice Universel :
   - **Front-Office (`agences-module.ts` / `.html`) :** garder uniquement la consultation publique (`GET /api/agences`, filtres, horaires, carte, `GET /api/agences/{id}/vehicules-disponibles` via OpenFeign) — masquer/retirer les formulaires d'ajout/édition/suppression du Front-Office public (protégés `ADMIN` par la Gateway).
   - **Admin (`agences-admin.ts` / `.html`) :** extraire tes formulaires CRUD (`POST/PUT/DELETE /api/agences/**` et points de retrait) + `GET /api/agences/statistiques` dans `AgencesAdminComponent` pour l'onglet *Agences* du `/backoffice`.
3. **Tester sur ton PC (`http://localhost:4200`) :**
   - Sans connexion (ou en `CLIENT`) : `/agences` charge les 12 agences + flotte disponible sans erreur `401/403`.
   - En `ADMIN` dans ton composant admin : création/modification/suppression passe avec `200`/`201`.
4. **Push ta branche :**
   ```powershell
   git add Frontend/DriveAway/src/app/agences
   git commit -m "refactor(front-mahmoud): split public agencies view and ADMIN backoffice tab"
   git push -u origin front-mahmoud
   ```

---

### 5. Farah (`maintenance-service :8086` — Dossier `src/app/maintenance/`)

1. **Créer ta branche et ton dossier :**
   ```powershell
   git checkout -b front-farah
   mkdir Frontend\DriveAway\src\app\maintenance
   ```
2. **Créer tes fichiers dans `Frontend/DriveAway/src/app/maintenance/` :**
   *(Attention : dans la Gateway, **tout** `/api/maintenance/**` exige le rôle **`ADMIN`**.)*
   - `maintenance.models.ts` : `Intervention`, `InterventionRequestDTO` (`vehiculeId`, `type`, `statut`, `kilometrage`, `garageNom`, `pieces`), `Immobilisation`.
   - `maintenance-api.service.ts` (`HttpClient`, base `/api/maintenance`) :
     - **Interventions :** `GET /api/maintenance/interventions`, `POST /api/maintenance/interventions`, `PUT/PATCH/DELETE /api/maintenance/interventions/{id}`
     - **Immobilisations :** `GET /api/maintenance/immobilisations`, `POST /api/maintenance/immobilisations` (`{ vehiculeId, motif, dateFinPrevue }`), `PATCH /api/maintenance/immobilisations/{id}/lever`, `DELETE /api/maintenance/immobilisations/{id}`.
   - `maintenance-admin.ts` & `.html` : onglet complet pour `/backoffice` (liste & création interventions, liste immobilisations + bouton **Lever l'immobilisation**).
   - *(Note : côté Front-Office `drive-page.html`, le formulaire de simulation sera remplacé au merge par un panneau redirigeant les admins vers `/backoffice`.)*
3. **Tester sur ton PC (`http://localhost:4200`) :**
   - Connectée en `admin` (`admin123`) : crée une immobilisation sur `vehiculeId: 1`, puis clique sur **Lever** -> vérifie `201`/`200` dans `Network` et que RabbitMQ (`notification.user`) enregistre la notification dans MongoDB (`GET /api/notifications`).
4. **Push ta branche :**
   ```powershell
   git add Frontend/DriveAway/src/app/maintenance
   git commit -m "feat(front-farah): add ADMIN maintenance and immobilizations Angular module"
   git push -u origin front-farah
   ```

---

## Partie C — Après que Tout le Monde ait Push
1. Signalez à Achref que votre branche `front-<prenom>` est testée et poussée.
2. Achref réalise la **fusion finale sur `main`**, branche tous les onglets dans `/backoffice` et `drive-page`, puis lance :
   ```powershell
   docker compose up -d --build frontend
   ```
3. On re-vérifie ensemble tout le parcours client (`CLIENT`) et administrateur (`ADMIN`) sur `http://localhost:4200` -> projet terminé !
