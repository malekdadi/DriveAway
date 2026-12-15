import os
import socket


def detect_preferred_ip() -> str:
    """Resolve explicit INSTANCE_IP, or prefer Tailscale (100.x), or fallback to local host IP."""
    explicit = os.getenv("INSTANCE_IP", "").strip()
    if explicit:
        return explicit
    try:
        hostname = socket.gethostname()
        for info in socket.getaddrinfo(hostname, None, socket.AF_INET):
            ip = info[4][0]
            if ip.startswith("100."):
                return ip
        for info in socket.getaddrinfo(hostname, None, socket.AF_INET):
            ip = info[4][0]
            if not ip.startswith("127.") and not ip.startswith("192.168.56."):
                return ip
    except OSError:
        pass
    return "127.0.0.1"


class Config:
    APP_NAME = os.getenv("SPRING_APPLICATION_NAME", "notification-service")
    PORT = int(os.getenv("PORT", os.getenv("SERVER_PORT", "8088")))
    INSTANCE_IP = detect_preferred_ip()
    EUREKA_SERVER_URL = os.getenv("EUREKA_SERVER_URL", "http://localhost:8761/eureka/")
    EUREKA_ENABLED = os.getenv("EUREKA_CLIENT_ENABLED", "true").lower() == "true"

    MONGO_URI = os.getenv("MONGO_URI", "mongodb://localhost:27017/")
    MONGO_DB = os.getenv("MONGO_DB", "driveaway_notifications")
    MONGO_REQUIRED = os.getenv("MONGO_REQUIRED", "false").lower() == "true"

    RABBITMQ_HOST = os.getenv("SPRING_RABBITMQ_HOST", os.getenv("RABBITMQ_HOST", "localhost"))
    RABBITMQ_PORT = int(os.getenv("SPRING_RABBITMQ_PORT", os.getenv("RABBITMQ_PORT", "5672")))
    RABBITMQ_USER = os.getenv("SPRING_RABBITMQ_USER", os.getenv("RABBITMQ_USER", "guest"))
    RABBITMQ_PASS = os.getenv("SPRING_RABBITMQ_PASS", os.getenv("RABBITMQ_PASS", "guest"))
    RABBITMQ_ENABLED = os.getenv("RABBITMQ_ENABLED", "true").lower() == "true"

    _raw_queues = os.getenv("NOTIFICATION_QUEUES", "notification.user,driveaway.notifications")
    QUEUES = tuple(q.strip() for q in _raw_queues.split(",") if q.strip())
