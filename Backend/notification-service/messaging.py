from __future__ import annotations

import json
import logging
import threading
import time
from typing import Iterable

import pika

from db import NotificationStore

log = logging.getLogger("notification-service.rabbitmq")


class RabbitMQNotificationWorker:
    """Background RabbitMQ consumer that persists incoming domain events in MongoDB."""

    def __init__(
        self,
        host: str,
        port: int,
        username: str,
        password: str,
        queues: Iterable[str],
        store: NotificationStore,
    ) -> None:
        self.host = host
        self.port = port
        self.username = username
        self.password = password
        self.queues = tuple(queues)
        self.store = store
        self.connected = False
        self._stop_event = threading.Event()
        self._thread: threading.Thread | None = None

    def start(self) -> None:
        if self._thread and self._thread.is_alive():
            return
        self._thread = threading.Thread(target=self._run_loop, name="rabbitmq-consumer", daemon=True)
        self._thread.start()

    def stop(self) -> None:
        self._stop_event.set()

    def _run_loop(self) -> None:
        while not self._stop_event.is_set():
            connection = None
            try:
                credentials = pika.PlainCredentials(self.username, self.password)
                params = pika.ConnectionParameters(
                    host=self.host,
                    port=self.port,
                    credentials=credentials,
                    connection_attempts=1,
                    socket_timeout=3,
                    heartbeat=30,
                )
                connection = pika.BlockingConnection(params)
                channel = connection.channel()
                for queue_name in self.queues:
                    channel.queue_declare(queue=queue_name, durable=True)
                    channel.basic_consume(
                        queue=queue_name,
                        on_message_callback=self._build_callback(queue_name),
                        auto_ack=True,
                    )
                self.connected = True
                log.info("Connected to RabbitMQ %s:%s listening on %s", self.host, self.port, ", ".join(self.queues))
                while not self._stop_event.is_set():
                    connection.process_data_events(time_limit=1)
            except Exception as exc:
                self.connected = False
                log.warning("RabbitMQ unavailable (%s:%s): %s — retrying in 10s", self.host, self.port, exc)
                self._stop_event.wait(10)
            finally:
                self.connected = False
                if connection and connection.is_open:
                    try:
                        connection.close()
                    except Exception:
                        pass

    def _build_callback(self, queue_name: str):
        def _on_message(_ch, _method, _properties, body: bytes) -> None:
            raw = body.decode("utf-8", errors="replace").strip()
            log.info("RabbitMQ event received [%s]: %s", queue_name, raw)
            payload = self._normalize_event(queue_name, raw)
            self.store.create(payload)

        return _on_message

    @staticmethod
    def _normalize_event(queue_name: str, raw: str) -> dict[str, str]:
        try:
            data = json.loads(raw)
            if isinstance(data, dict) and data.get("message"):
                return {
                    "destinataire": str(data.get("destinataire", "client@driveaway.tn")),
                    "titre": str(data.get("titre", f"Event {queue_name}")),
                    "message": str(data["message"]),
                    "type": str(data.get("type", "EVENT")),
                    "canal": "RABBITMQ",
                    "sourceService": str(data.get("sourceService", queue_name)),
                    "statut": "NON_LUE",
                }
        except json.JSONDecodeError:
            pass

        return {
            "destinataire": "client@driveaway.tn",
            "titre": f"Notification RabbitMQ [{queue_name}]",
            "message": raw or "(message vide)",
            "type": "EVENT",
            "canal": "RABBITMQ",
            "sourceService": queue_name,
            "statut": "NON_LUE",
        }
