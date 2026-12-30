from __future__ import annotations

from typing import Any


def build_openapi_spec(port: int) -> dict[str, Any]:
    return {
        "openapi": "3.0.1",
        "info": {
            "title": "DriveAway - Notification Service API (Commun Flask + MongoDB)",
            "description": (
                "Microservice commun polyglotte (Python / Flask + MongoDB + RabbitMQ + Eureka) "
                "chargé de centraliser, persister et exposer les notifications utilisateurs de DriveAway."
            ),
            "version": "1.0.0",
        },
        "servers": [
            {"url": "/", "description": "Current Server (Gateway or Direct)"},
            {"url": f"http://localhost:{port}", "description": "Direct Flask Instance"},
        ],
        "components": {
            "securitySchemes": {
                "bearerAuth": {
                    "type": "http",
                    "scheme": "bearer",
                    "bearerFormat": "JWT",
                    "description": "Jeton JWT Keycloak (validé sur l'API Gateway pour /api/notifications/**)",
                }
            }
        },
        "security": [{"bearerAuth": []}],
        "paths": {
            "/api/notifications/hello": {
                "get": {
                    "tags": ["Notification Commun"],
                    "summary": "Endpoint hello (Atelier Eureka Multi-Langage)",
                    "responses": {"200": {"description": "Service greeting and metadata"}},
                }
            },
            "/api/notifications/status": {
                "get": {
                    "tags": ["Notification Commun"],
                    "summary": "Statut du microservice, MongoDB et RabbitMQ",
                    "responses": {"200": {"description": "Service health & queue config"}},
                }
            },
            "/api/notifications": {
                "get": {
                    "tags": ["Notifications MongoDB"],
                    "summary": "Lister toutes les notifications stockées dans MongoDB",
                    "parameters": [
                        {"name": "type", "in": "query", "schema": {"type": "string"}},
                        {"name": "sourceService", "in": "query", "schema": {"type": "string"}},
                        {"name": "statut", "in": "query", "schema": {"type": "string"}},
                        {"name": "destinataire", "in": "query", "schema": {"type": "string"}},
                        {"name": "includeBroadcast", "in": "query", "schema": {"type": "boolean"}},
                    ],
                    "responses": {"200": {"description": "Liste des notifications"}},
                },
                "post": {
                    "tags": ["Notifications MongoDB"],
                    "summary": "Créer et persister une notification dans MongoDB",
                    "requestBody": {
                        "required": True,
                        "content": {
                            "application/json": {
                                "schema": {
                                    "type": "object",
                                    "required": ["message"],
                                    "properties": {
                                        "destinataire": {"type": "string", "example": "client@driveaway.tn"},
                                        "titre": {"type": "string", "example": "Reservation confirmee"},
                                        "message": {"type": "string", "example": "Votre voiture est prete."},
                                        "type": {"type": "string", "example": "INFO"},
                                        "canal": {"type": "string", "example": "EMAIL"},
                                        "sourceService": {"type": "string", "example": "reservation-service"},
                                    },
                                }
                            }
                        },
                    },
                    "responses": {"201": {"description": "Notification créée"}, "400": {"description": "Payload invalide"}},
                },
            },
            "/api/notifications/{id}": {
                "get": {
                    "tags": ["Notifications MongoDB"],
                    "summary": "Consulter une notification par ID MongoDB",
                    "parameters": [{"name": "id", "in": "path", "required": True, "schema": {"type": "string"}}],
                    "responses": {"200": {"description": "Notification trouvée"}, "404": {"description": "Introuvable"}},
                },
                "delete": {
                    "tags": ["Notifications MongoDB"],
                    "summary": "Supprimer une notification par ID MongoDB",
                    "parameters": [{"name": "id", "in": "path", "required": True, "schema": {"type": "string"}}],
                    "responses": {"204": {"description": "Supprimée"}, "404": {"description": "Introuvable"}},
                },
            },
            "/api/notifications/{id}/lue": {
                "patch": {
                    "tags": ["Notifications MongoDB"],
                    "summary": "Marquer une notification comme LUE",
                    "parameters": [{"name": "id", "in": "path", "required": True, "schema": {"type": "string"}}],
                    "responses": {"200": {"description": "Mise à jour"}, "404": {"description": "Introuvable"}},
                }
            },
            "/api/notifications/tout-lire": {
                "patch": {
                    "tags": ["Notifications MongoDB"],
                    "summary": "Marquer toutes les notifications d'un utilisateur comme LUES",
                    "parameters": [
                        {"name": "destinataire", "in": "query", "schema": {"type": "string"}},
                        {"name": "includeBroadcast", "in": "query", "schema": {"type": "boolean"}},
                    ],
                    "responses": {"200": {"description": "Nombre de notifications mises à jour"}},
                }
            },
            "/api/notifications/stats": {
                "get": {
                    "tags": ["Notifications MongoDB"],
                    "summary": "Statistiques d'agrégation MongoDB",
                    "responses": {"200": {"description": "Compteurs par statut, source et type"}},
                }
            },
        },
    }


SWAGGER_HTML = """<!DOCTYPE html>
<html lang="fr">
<head>
  <meta charset="UTF-8" />
  <title>Notification Service - Swagger UI</title>
  <link rel="stylesheet" href="https://unpkg.com/swagger-ui-dist@5/swagger-ui.css" />
</head>
<body>
  <div id="swagger-ui"></div>
  <script src="https://unpkg.com/swagger-ui-dist@5/swagger-ui-bundle.js"></script>
  <script>
    window.onload = () => {
      SwaggerUIBundle({ url: '/v3/api-docs', dom_id: '#swagger-ui' });
    };
  </script>
</body>
</html>
"""
