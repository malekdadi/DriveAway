# DriveAway — Branche `gestion_vehicule_categorie`

**Auteur :** Achref Reguiai  
**Objet de cette branche :** Développement du microservice **`vehicule-service` (Véhicules & Catégories)** sur la plateforme DriveAway (AWD · ESPRIT).

- Documentation détaillée et guide complet d'exécution du microservice : [Backend/vehicule-service/README.md](Backend/vehicule-service/README.md)
- Pour le guide global multi-conteneurs (14 services Docker, API Gateway, Keycloak, Angular Front-Office + Backoffice, OpenFeign & RabbitMQ), se référer à la branche **`main`**.

---

## Contenu de la branche

- **`Backend/vehicule-service/`** :
  - Entités JPA `Vehicule` & `Categorie` (base H2 `vehiculedb`)
  - Contrôleurs REST `/api/vehicules` & `/api/categories` + `BackofficeController` (Thymeleaf)
  - Sécurité Keycloak JWT (`SecurityConfig.java`) : `GET` public, écritures & Backoffice `ADMIN`
  - RabbitMQ (`RabbitMQConfig`, `VehiculeProducer`, `VehiculeConsumer`)
  - Observabilité Actuator + `VehiculeFleetHealthIndicator` + Swagger OpenAPI (`/swagger-ui.html`)
  - Tests automatisés (`VehiculeServiceApplicationTests`)
