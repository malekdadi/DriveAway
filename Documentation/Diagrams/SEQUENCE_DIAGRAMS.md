# DriveAway — Diagrammes de Séquence des Scénarios Démontrés

Ce document regroupe les diagrammes de séquence des principaux scénarios distribués exécutés à travers **Angular (Nginx)**, l'**API Gateway (Spring Cloud Gateway)**, **Keycloak**, **Netflix Eureka**, **OpenFeign**, **RabbitMQ** et les **7 microservices**.

---

## 1. Authentification Keycloak, Inscription & Notifications de Bienvenue

```mermaid
sequenceDiagram
    autonumber
    actor User as Client / Admin (Navigateur)
    participant Front as Frontend Angular (:4200)
    participant GW as API Gateway (:8080)
    participant KC as Keycloak (:8089)
    participant US as utilisateur-service (:8081)
    participant RMQ as RabbitMQ (:5672)
    participant NS as notification-service (:8088 / MongoDB)

    User->>Front: Ouvre la fenêtre Inscription / Connexion
    Front->>GW: GET /api/users/captcha/generate
    GW->>US: lb://UTILISATEUR-SERVICE /api/users/captcha/generate
    US-->>Front: { captchaId, question }

    alt Inscription nouveau client
        User->>Front: Remplit formulaire + réponse Captcha
        Front->>GW: POST /api/users/captcha/verify
        GW->>US: Validation Captcha
        Front->>GW: POST /api/auth/register
        GW->>KC: Crée l'utilisateur dans realm driveaway (rôle CLIENT)
        GW->>US: Synchronise User + Profil dans H2
        US->>RMQ: Publie événement notification.user (Bienvenue)
        RMQ-->>NS: Consomme notification.user
        NS->>NS: Enregistre notification dans MongoDB
    end

    User->>Front: Connexion (Direct Grant ou Google Sign-In)
    Front->>KC: POST /realms/driveaway/protocol/openid-connect/token
    KC-->>Front: JWT Access Token + Refresh Token (rôle CLIENT ou ADMIN)
    Note over Front: L'intercepteur Angular bearer attache Authorization: Bearer <JWT> à /api/**
```

---

## 2. Consultation Catalogue & Recommandation IA (Gemini Top 3)

```mermaid
sequenceDiagram
    autonumber
    actor Client as Client authentifié
    participant Front as Frontend Angular (:4200)
    participant GW as API Gateway (:8080)
    participant VS as vehicule-service (:8087 / H2)
    participant RS as reservation-service (:8082 / MySQL)
    participant AI as Google Gemini API

    Client->>Front: Ouvre /vehicules (filtre marque / catégorie / tri)
    Front->>GW: GET /api/vehicules & GET /api/categories (public)
    GW->>VS: lb://VEHICULE-SERVICE (LoadBalancer Random)
    VS-->>Front: Liste des véhicules & catégories

    Note over Front,AI: Encadré Top 3 IA visible uniquement pour utilisateur connecté
    Front->>GW: POST /api/reservations/recommandations + Bearer JWT
    GW->>GW: Valide JWT Keycloak (CLIENT ou ADMIN)
    GW->>RS: lb://RESERVATION-SERVICE /api/reservations/recommandations
    RS->>VS: OpenFeign VehiculeClient.getVehiculesDisponibles() via Eureka
    VS-->>RS: Véhicules disponibles + tarifs officiels
    RS->>AI: POST generateContent / interactions (historique + préférences)
    alt Gemini disponible
        AI-->>RS: Top 3 classé + justification personnalisée
    else Fallback déterministe
        RS->>RS: Score algorithmique local (préférences & budget)
    end
    RS-->>Front: { modeleIa, utiliseIa, top3[] }
```

---

## 3. Cycle Complet Réservation → Contrat PDF/QR → Facturation & Paiement Stripe

```mermaid
sequenceDiagram
    autonumber
    actor Client as Client (JWT CLIENT)
    actor Admin as Admin (JWT ADMIN)
    participant Front as Frontend Angular (:4200)
    participant GW as API Gateway (:8080)
    participant RS as reservation-service (:8082 / MySQL)
    participant VS as vehicule-service (:8087)
    participant FS as facturation-service (:8083 / MySQL)
    participant RMQ as RabbitMQ (:5672)
    participant NS as notification-service (:8088 / MongoDB)

    Client->>Front: Crée une réservation (véhicule, agence, dates)
    Front->>GW: POST /api/reservations + Bearer JWT
    GW->>RS: lb://RESERVATION-SERVICE
    RS->>VS: OpenFeign vérifie véhicule & tarif officiel
    RS->>RS: Contrôle anti-conflit de dates + remise durée
    RS->>RMQ: Publie événement réservation créée
    RMQ-->>NS: Persiste notification MongoDB
    RS-->>Front: 201 Created (EN_ATTENTE)

    Admin->>Front: Confirme réservation & génère contrat
    Front->>GW: PATCH /api/reservations/{id}/confirmation + JWT ADMIN
    GW->>RS: Confirme réservation & génère PDF + QR Code de vérification

    Client->>Front: Règle sa facture (Espèces ou Stripe Test)
    Front->>GW: POST /api/factures & POST /api/paiements/stripe/checkout
    GW->>FS: lb://FACTURATION-SERVICE
    FS->>VS: OpenFeign VehiculeClient (enrichissement véhicule)
    FS->>RS: OpenFeign ReservationClient (montant réservation)
    FS->>RMQ: Publie événement paiement sur paiementQueue / notification.user
    RMQ-->>NS: Notification reçue & stockée dans MongoDB
    FS-->>Front: Facture PDF + statut PAYEE
```

---

## 4. Maintenance, Immobilisation Asynchrone & Tracking Flotte

```mermaid
sequenceDiagram
    autonumber
    actor Admin as Admin (Backoffice)
    participant Front as Angular Backoffice (:4200/backoffice)
    participant GW as API Gateway (:8080)
    participant MS as maintenance-service (:8086 / H2)
    participant VS as vehicule-service (:8087 / H2)
    participant RMQ as RabbitMQ (:5672)
    participant NS as notification-service (:8088 / MongoDB)

    Admin->>Front: Déclare une intervention / immobilisation
    Front->>GW: POST /api/maintenance/immobilisations + JWT ADMIN
    GW->>GW: Vérifie JWT & rôle ROLE_ADMIN (403 si CLIENT, 401 si anonyme)
    GW->>MS: lb://MAINTENANCE-SERVICE
    MS->>MS: Enregistre Immobilisation (ACTIVE)
    MS->>VS: PATCH /api/vehicules/{id}/statut -> EN_MAINTENANCE
    MS->>RMQ: Publie sur queue vehicule.immobilise
    par Consommateurs RabbitMQ
        RMQ-->>VS: VehiculeConsumer reçoit vehicule.immobilise
        RMQ-->>NS: Consumer enregistre alerte dans MongoDB
    end
    MS-->>Front: 201 Created

    Note over Admin,NS: Clôture / Levée d'immobilisation
    Admin->>Front: Clique sur "Lever immobilisation"
    Front->>GW: PATCH /api/maintenance/immobilisations/{id}/lever + JWT ADMIN
    GW->>MS: Passe statut à LEVEE + remet véhicule DISPONIBLE
    MS->>RMQ: Publie notification.user
    RMQ-->>NS: Stocke notification dans MongoDB
    Front->>GW: GET /api/notifications (cloche header)
    GW->>NS: Retourne l'historique des alertes temps réel
```
