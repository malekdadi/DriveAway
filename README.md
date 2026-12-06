# API Gateway — DriveAway

Point d'entrée unique de l'architecture microservices DriveAway.
Basé sur **Spring Cloud Gateway** + **Eureka** (cours Chapitre 5).

---

## Architecture

```
Client → API Gateway (:8085)
              ├── /maintenances/**   → lb://maintenance-service  (:8086)
              ├── /reservations/**   → lb://reservation-service
              ├── /vehicules/**      → lb://vehicule-service
              └── /clients/**        → lb://client-service
```

---

## Démarrage

### Prérequis
1. **Eureka Server** doit tourner sur `http://100.78.116.80:8761`
2. Les microservices cibles doivent être enregistrés dans Eureka

### Lancer la Gateway
```bash
mvn spring-boot:run
```
La Gateway démarre sur le port **8085**.

---

## Routage

### Configuration dynamique (active par défaut)
Définie dans `application.properties` via le schéma `lb://` :
```properties
spring.cloud.gateway.routes[0].uri=lb://maintenance-service
```
La Gateway interroge Eureka à chaque requête pour résoudre l'instance.

### Configuration statique (Partie 4 du cours)
Disponible dans `GatewayRoutesConfig.java` (décommenter `@Bean`).

---

## Load Balancing (Partie 5 du cours)

| Algorithme    | Description                                      | Configuré sur         |
|---------------|--------------------------------------------------|-----------------------|
| Round Robin   | Par défaut — distribution cyclique               | Tous les services     |
| **Random**    | Instance aléatoire à chaque requête              | `maintenance-service` |

La classe `MaintenanceServiceLoadBalancer` applique `RandomLoadBalancer`
uniquement à `maintenance-service` via `@LoadBalancerClient`.

---

## Logs de routage (Partie 3 de l'atelier)

Les logs DEBUG sont activés dans `application.properties` :
```properties
logging.level.org.springframework.cloud.gateway=DEBUG
logging.level.reactor.netty.http.client=DEBUG
logging.level.org.springframework.cloud.loadbalancer=DEBUG
```
Chaque requête affiche l'instance Eureka sélectionnée.

---

## Endpoints utiles

| URL                                         | Description                        |
|---------------------------------------------|------------------------------------|
| `http://localhost:8085/actuator/health`     | Santé de la Gateway                |
| `http://localhost:8085/actuator/gateway`    | Routes actives                     |
| `http://localhost:8085/maintenances`        | Proxy → maintenance-service        |
| `http://localhost:8085/fallback/maintenance`| Réponse de secours (fallback)      |

---

## Réponses aux questions de l'atelier

### Question 2.b — Algorithme par défaut
L'algorithme utilisé par défaut est **Round Robin** (`RoundRobinLoadBalancer`).
On peut le vérifier dans les logs DEBUG : chaque requête successive sélectionne
une instance différente de façon cyclique.

### Question 3 — Algorithme Random sur maintenance-service
Configuré dans :
- `LoadBalancerConfig.java` → déclare `RandomLoadBalancer`
- `MaintenanceServiceLoadBalancer.java` → `@LoadBalancerClient(name = "maintenance-service")`
