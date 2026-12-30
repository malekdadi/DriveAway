from __future__ import annotations

from datetime import datetime, timezone
import logging

from flask import Flask, Response, jsonify, request

from config import Config
from db import NotificationStore
from eureka_reg import register_with_eureka
from messaging import RabbitMQNotificationWorker
from openapi_spec import SWAGGER_HTML, build_openapi_spec

logging.basicConfig(
    level=logging.INFO,
    format="%(asctime)s [%(levelname)s] %(name)s - %(message)s",
)


def create_app(
    *,
    enable_eureka: bool | None = None,
    enable_rabbitmq: bool | None = None,
    store: NotificationStore | None = None,
) -> Flask:
    app = Flask(__name__)

    notif_store = store or NotificationStore(
        mongo_uri=Config.MONGO_URI,
        db_name=Config.MONGO_DB,
        mongo_required=Config.MONGO_REQUIRED,
    )

    rabbit_worker = RabbitMQNotificationWorker(
        host=Config.RABBITMQ_HOST,
        port=Config.RABBITMQ_PORT,
        username=Config.RABBITMQ_USER,
        password=Config.RABBITMQ_PASS,
        queues=Config.QUEUES,
        store=notif_store,
    )

    use_rabbitmq = Config.RABBITMQ_ENABLED if enable_rabbitmq is None else enable_rabbitmq
    if use_rabbitmq:
        rabbit_worker.start()

    use_eureka = Config.EUREKA_ENABLED if enable_eureka is None else enable_eureka
    if use_eureka:
        register_with_eureka(
            app_name=Config.APP_NAME,
            port=Config.PORT,
            instance_ip=Config.INSTANCE_IP,
            eureka_server_url=Config.EUREKA_SERVER_URL,
        )

    app.config["NOTIFICATION_STORE"] = notif_store
    app.config["RABBIT_WORKER"] = rabbit_worker

    @app.get("/")
    def home():
        return jsonify(
            {
                "service": Config.APP_NAME,
                "stack": "Python / Flask + MongoDB + RabbitMQ + Eureka",
                "port": Config.PORT,
                "storageBackend": notif_store.backend_mode,
                "swagger": "/swagger-ui.html",
                "openapi": "/v3/api-docs",
                "health": "/actuator/health",
            }
        )

    @app.get("/api/notifications/hello")
    def hello():
        return jsonify(
            {
                "message": "Hello from DriveAway Notification Service (Python Flask + MongoDB)!",
                "service": Config.APP_NAME,
                "port": Config.PORT,
                "instanceIp": Config.INSTANCE_IP,
                "storageBackend": notif_store.backend_mode,
            }
        )

    @app.get("/api/notifications/status")
    def status():
        return jsonify(
            {
                "service": Config.APP_NAME,
                "stack": "Python / Flask + MongoDB",
                "port": Config.PORT,
                "statut": "UP",
                "storageBackend": notif_store.backend_mode,
                "rabbitmqConnected": rabbit_worker.connected,
                "queuesEcoutees": list(Config.QUEUES),
                "totalNotifications": notif_store.stats()["total"],
                "timestamp": datetime.now(timezone.utc).isoformat(),
            }
        )

    @app.get("/api/notifications/architecture")
    def architecture():
        return jsonify(
            {
                "service": Config.APP_NAME,
                "technologie": "Python 3.12 + Flask + PyMongo (MongoDB) + Pika (RabbitMQ) + py-eureka-client",
                "role": "Microservice commun centralisant les notifications utilisateurs via REST et RabbitMQ",
                "database": {"engine": "MongoDB", "db": Config.MONGO_DB, "mode": notif_store.backend_mode},
                "queues": list(Config.QUEUES),
                "discovery": Config.EUREKA_SERVER_URL,
            }
        )

    @app.get("/api/notifications")
    def list_notifications():
        include_broadcast = str(request.args.get("includeBroadcast", "false")).lower() == "true"
        items = notif_store.list_notifications(
            notif_type=request.args.get("type"),
            source_service=request.args.get("sourceService"),
            statut=request.args.get("statut"),
            destinataire=request.args.get("destinataire"),
            include_broadcast=include_broadcast,
            viewer_role=request.args.get("role"),
        )
        return jsonify(items)

    @app.get("/api/notifications/stats")
    def notification_stats():
        return jsonify(notif_store.stats())

    @app.patch("/api/notifications/tout-lire")
    def mark_all_notifications_read():
        payload = request.get_json(silent=True) or {}
        destinataire = request.args.get("destinataire") or (
            payload.get("destinataire") if isinstance(payload, dict) else None
        )
        viewer_role = request.args.get("role") or (
            payload.get("role") if isinstance(payload, dict) else None
        )
        include_broadcast = (
            str(request.args.get("includeBroadcast", "true")).lower() == "true"
            if destinataire
            else False
        )
        updated_count = notif_store.mark_all_as_read(
            destinataire=destinataire,
            include_broadcast=include_broadcast,
            viewer_role=viewer_role,
        )
        return jsonify({"updated": updated_count})

    @app.delete("/api/notifications/tout-effacer")
    def clear_all_notifications():
        destinataire = request.args.get("destinataire")
        viewer_role = request.args.get("role")
        include_broadcast = (
            str(request.args.get("includeBroadcast", "true")).lower() == "true"
            if destinataire
            else False
        )
        cleared_count = notif_store.clear_all_for_user(
            destinataire=destinataire,
            include_broadcast=include_broadcast,
            viewer_role=viewer_role,
        )
        return jsonify({"cleared": cleared_count})

    @app.get("/api/notifications/<notif_id>")
    def get_notification(notif_id: str):
        item = notif_store.get_by_id(notif_id)
        if not item:
            return jsonify({"error": "Notification introuvable", "id": notif_id}), 404
        return jsonify(item)

    @app.post("/api/notifications")
    def create_notification():
        payload = request.get_json(silent=True)
        if not isinstance(payload, dict) or not str(payload.get("message", "")).strip():
            return jsonify({"error": "Le champ 'message' est obligatoire"}), 400
        created = notif_store.create(payload)
        return jsonify(created), 201

    @app.patch("/api/notifications/<notif_id>/lue")
    def mark_notification_read(notif_id: str):
        payload = request.get_json(silent=True) or {}
        lecteur = request.args.get("lecteur") or (
            payload.get("lecteur") if isinstance(payload, dict) else None
        )
        updated = notif_store.mark_as_read(notif_id, lecteur=lecteur)
        if not updated:
            return jsonify({"error": "Notification introuvable", "id": notif_id}), 404
        return jsonify(updated)

    @app.delete("/api/notifications/<notif_id>")
    def delete_notification(notif_id: str):
        if not notif_store.delete(notif_id):
            return jsonify({"error": "Notification introuvable", "id": notif_id}), 404
        return "", 204

    @app.get("/actuator/health")
    def actuator_health():
        return jsonify(
            {
                "status": "UP",
                "components": {
                    "mongodb": {
                        "status": "UP",
                        "details": {
                            "database": Config.MONGO_DB,
                            "mode": notif_store.backend_mode,
                        },
                    },
                    "rabbitmq": {
                        "status": "UP" if rabbit_worker.connected else "OUT_OF_SERVICE_IGNORED",
                        "details": {"host": f"{Config.RABBITMQ_HOST}:{Config.RABBITMQ_PORT}"},
                    },
                },
            }
        )

    @app.get("/actuator/info")
    def actuator_info():
        return jsonify(
            {
                "app": {
                    "name": Config.APP_NAME,
                    "version": "1.0.0",
                    "description": "DriveAway Common Notification Microservice (Flask + MongoDB + RabbitMQ)",
                    "stack": "Python / Flask / MongoDB",
                    "team": "DriveAway - Commun",
                }
            }
        )

    @app.get("/v3/api-docs")
    def openapi_docs():
        return jsonify(build_openapi_spec(Config.PORT))

    @app.get("/swagger-ui.html")
    def swagger_ui():
        return Response(SWAGGER_HTML, mimetype="text/html")

    return app


if __name__ == "__main__":
    flask_app = create_app()
    flask_app.run(host="0.0.0.0", port=Config.PORT, debug=False, use_reloader=False)
