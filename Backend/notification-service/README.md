# DriveAway — Notification Service (`Backend/notification-service`)

**Microservice commun polyglotte (Python / Flask + MongoDB + RabbitMQ + Eureka)**

## Role dans l'architecture
1. **Persistence NoSQL MongoDB (`pymongo`)** : stocke l'historique complet des notifications DriveAway (`destinataire`, `titre`, `message`, `type`, `canal`, `sourceService`, `statut`, `createdAt`).
   - Se connecte automatiquement a MongoDB (`MONGO_URI=mongodb://localhost:27017/`).
   - En developpement local sans serveur MongoDB installe, bascule proprement sur `mongomock` (sauf si `MONGO_REQUIRED=true`).
2. **Consumer Asynchrone RabbitMQ (`pika`)** : ecoute les queues durables (`notification.user`, `driveaway.notifications`) et enregistre automatiquement chaque evenement dans MongoDB.
3. **Discovery Eureka (`py-eureka-client`)** : s'enregistre dynamiquement sous `NOTIFICATION-SERVICE` sur `http://localhost:8761/eureka/` (ou Tailscale `EUREKA_SERVER_URL`), et lit `PORT` pour lancer plusieurs instances (`8088`, `8098`, etc.).
4. **Endpoints REST, Actuator & OpenAPI** :
   - `GET /api/notifications/hello`
   - `GET /api/notifications/status` & `/architecture`
   - `GET /api/notifications` (filtres `type`, `sourceService`, `statut`, `destinataire`)
   - `GET /api/notifications/{id}`
   - `POST /api/notifications`
   - `PATCH /api/notifications/{id}/lue`
   - `DELETE /api/notifications/{id}`
   - `GET /api/notifications/stats`
   - `GET /actuator/health` & `/actuator/info`
   - `GET /v3/api-docs` & `/swagger-ui.html`

## Lancement local (sans Docker)

```powershell
cd Backend\notification-service
.\Run-Notification.cmd
```

2e instance pour tester le Load Balancing (`RoundRobin` via API Gateway) :

```powershell
$env:PORT = "8098"
.\Run-Notification.cmd
```

## Tests unitaires

```powershell
cd Backend\notification-service
.venv\Scripts\pytest.exe -v
```
