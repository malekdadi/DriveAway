from __future__ import annotations

import atexit
import logging

import py_eureka_client.eureka_client as eureka_client

log = logging.getLogger("notification-service.eureka")

_started = False


def register_with_eureka(app_name: str, port: int, instance_ip: str, eureka_server_url: str) -> None:
    """Register this Flask microservice with the central Netflix Eureka server."""
    global _started
    if _started:
        return
    clean_server = eureka_server_url.rstrip("/")
    try:
        eureka_client.init(
            eureka_server=clean_server,
            app_name=app_name,
            instance_id=f"{app_name}:{instance_ip}:{port}",
            instance_port=port,
            instance_ip=instance_ip,
            instance_host=instance_ip,
            home_page_url=f"http://{instance_ip}:{port}/",
            status_page_url=f"http://{instance_ip}:{port}/actuator/info",
            health_check_url=f"http://{instance_ip}:{port}/actuator/health",
            renewal_interval_in_secs=10,
            duration_in_secs=30,
        )
        _started = True
        atexit.register(stop_eureka)
        log.info("Registered %s (%s:%s) with Eureka at %s", app_name.upper(), instance_ip, port, clean_server)
    except Exception as exc:
        log.warning("Eureka registration failed (service remains available locally): %s", exc)


def stop_eureka() -> None:
    global _started
    if not _started:
        return
    try:
        eureka_client.stop()
    except Exception:
        pass
    _started = False
