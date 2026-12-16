# 🚗 DriveAway — Vehicule & Categorie Service

**Author**: Achref Reguiai  
**Branch**: `gestion_vehicule_categorie` & `api-gateway`  
**Port**: `8087`  
**Stack**: Java 21 · Spring Boot `3.2.5` · Spring Cloud `2023.0.1` · Spring Data JPA (H2) · Thymeleaf · RabbitMQ (Spring AMQP) · Actuator · SpringDoc OpenAPI `2.5.0`

---

## 📌 Overview

The **Vehicule Service** is a core microservice of the **DriveAway** car rental platform. It manages the vehicle catalog and categories, exposes clean DTO REST APIs for the frontend and other microservices (`reservation-service`, `maintenance-service`), serves a **Dark-Themed Thymeleaf Backoffice** (`/backoffice`), integrates **Eureka Discovery + Spring Boot Actuator** observability, and participates in **asynchronous RabbitMQ messaging**.

---

## 🛠️ Tech Stack & Architecture

* **Language & Framework**: Java 21 · Spring Boot `3.2.5` · Spring Cloud `2023.0.1`
* **Data Persistence**: Spring Data JPA · H2 In-Memory Database (`jdbc:h2:mem:vehiculedb`)
* **Service Discovery**: Netflix Eureka Client (`@EnableDiscoveryClient`, `${EUREKA_SERVER_URL:http://localhost:8761/eureka/}`, `eureka.client.healthcheck.enabled=true`)
* **Observability (Actuator)**: `/actuator/health` (with custom **`VehiculeFleetHealthIndicator`**), `/actuator/info`, `/actuator/metrics`, `/actuator/loggers`
* **Asynchronous Messaging (RabbitMQ / Spring AMQP)**:
  * `RabbitMQConfig` declares durable queues: `vehicule.queue`, `vehicule.immobilise`, `location.terminee`
  * `VehiculeProducer` publishes notifications on vehicle creation (safe non-blocking fallback if RabbitMQ is offline)
  * `VehiculeConsumer` (`@RabbitListener`) consumes messages from all 3 queues
* **API Documentation**: SpringDoc OpenAPI 3 / Swagger UI (`/swagger-ui.html`)
* **Admin UI (Backoffice)**: Thymeleaf · Bootstrap 5.3 · Forward-header aware (`server.forward-headers-strategy: framework` so redirects stay on the API Gateway `:8080`)
* **Design Patterns**: Layered Architecture, immutable Java `record` DTOs, RFC 7807 `ProblemDetail` error handling (`GlobalExceptionHandler`)

---

## 🎯 Core Business Features

| # | Business Feature | Method / Endpoint | Description |
|---|---|---|---|
| **1** | **Duplicate Plate Prevention** | `VehiculeService.create/update` | Rejects duplicate license plates (HTTP `409 Conflict`). |
| **2** | **Duplicate Category Prevention** | `CategorieService.create/update` | Rejects duplicate category names (case-insensitive, HTTP `409`). |
| **3** | **Delete Protection for Categories** | `CategorieService.delete` | Blocks deleting categories that still contain vehicles. |
| **4** | **Available Cars Discovery** | `GET /api/vehicules/disponibles` | Returns only vehicles with status `DISPONIBLE`. |
| **5** | **Search & Filters** | `/search`, `/statut/{statut}`, `/categorie/{id}` | Brand search, status filter, category filter. |
| **6** | **Lookup by Exact Plate** | `GET /api/vehicules/immatriculation/{plate}` | Exact lookup by license plate. |
| **7** | **Inter-Service Status & Odometer** | `PATCH /api/vehicules/{id}/statut`, `/kilometrage` | Transitions vehicle state and updates mileage for other microservices. |
| **8** | **Fleet Status Statistics** | `GET /api/vehicules/stats/count-by-statut` | Counts vehicles grouped by status. |
| **9** | **Image Upload & Carousel** | `FileStorageService.saveFile` | Stores uploaded car/category images under `/uploads/`. |
| **10** | **Pagination & Sorting** | `GET /api/vehicules/page?page=0&size=6` | Server-side `Pageable` API + Backoffice pagination. |
| **11** | **RabbitMQ Event Notification** | `VehiculeProducer` / `VehiculeConsumer` | Publishes new vehicle events to `vehicule.queue` and listens to `vehicule.immobilise` / `location.terminee`. |
| **12** | **Custom HealthIndicator** | `GET /actuator/health` (`vehiculeFleet`) | Exposes live fleet metrics and upload storage readiness to Eureka. |

---

## 🚀 How to Run & Test

### 1. Standard Start
```powershell
cd Backend/vehicule-service
.\mvnw.cmd spring-boot:run
```

### 2. Multi-Instance Load Balancing Test (Second Instance on `:8097`)
```powershell
cd Backend/vehicule-service
.\mvnw.cmd spring-boot:run -Dspring-boot.run.arguments="--server.port=8097"
```

### 3. Access Endpoints
* **Backoffice UI (Direct / via Gateway)**: `http://localhost:8087/backoffice` · `http://localhost:8080/backoffice`
* **Swagger UI**: `http://localhost:8087/swagger-ui.html`
* **Actuator Health / Info / Loggers**: `http://localhost:8087/actuator/health` · `/actuator/info` · `/actuator/loggers`
* **H2 Console**: `http://localhost:8087/h2-console` (`jdbc:h2:mem:vehiculedb`, user `sa`, empty password)
