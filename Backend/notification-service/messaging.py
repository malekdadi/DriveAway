from __future__ import annotations

import json
import logging
import threading
from typing import Any, Iterable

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
                    if queue_name == "driveaway.notifications":
                        channel.exchange_declare(
                            exchange="driveaway.reservation",
                            exchange_type="topic",
                            durable=True,
                        )
                        channel.queue_bind(
                            queue=queue_name,
                            exchange="driveaway.reservation",
                            routing_key="#",
                        )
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
            if payload is None:
                log.info("RabbitMQ event ignored (non-user-significant): %s", raw)
                return
            self.store.create(payload)

        return _on_message

    @staticmethod
    def _normalize_event(queue_name: str, raw: str) -> dict[str, Any] | None:
        if raw.lstrip().upper().startswith("USER_CREATED"):
            return None
        try:
            data = json.loads(raw)
            if isinstance(data, dict):
                if str(data.get("evenement", "")).upper() == "USER_CREATED" or str(data.get("type", "")).upper() == "USER_CREATED":
                    return None
                if data.get("message"):
                    normalized: dict[str, Any] = {
                        "destinataire": str(data.get("destinataire") or "ALL_ADMINS"),
                        "titre": str(data.get("titre", f"Event {queue_name}")),
                        "message": str(data["message"]),
                        "type": str(data.get("type", "EVENT")),
                        "canal": "RABBITMQ",
                        "sourceService": str(data.get("sourceService", queue_name)),
                        "statut": "NON_LUE",
                    }
                    for opt_key in ("actionUrl", "actionLabel", "priorite"):
                        if data.get(opt_key):
                            normalized[opt_key] = str(data[opt_key])
                    if isinstance(data.get("details"), dict):
                        normalized["details"] = data["details"]
                    return normalized
                if data.get("evenement"):
                    return RabbitMQNotificationWorker._normalize_reservation_event(data)
        except json.JSONDecodeError:
            pass

        return RabbitMQNotificationWorker._normalize_plain_event(queue_name, raw)

    @staticmethod
    def _normalize_reservation_event(data: dict[str, Any]) -> dict[str, Any]:
        event_name = str(data.get("evenement", "reservation.event"))
        explicit_dest = data.get("email") or data.get("destinataire")
        destinataire = (
            str(explicit_dest).strip()
            if explicit_dest
            else ("admin@driveaway.tn" if event_name in {"contrat.retard", "flotte.transfert"} else "client@driveaway.tn")
        )
        res_id = data.get("reservationId")
        contrat_num = data.get("numeroContrat")
        details: dict[str, Any] = {}
        action_url = "/reservations"
        action_label = "Voir mes réservations"
        priorite = "NORMALE"

        if event_name == "contrat.signature.code":
            titre = f"Code signature contrat {contrat_num or ''}".strip()
            msg = f"Votre code OTP pour signer le contrat {contrat_num} est {data.get('code')}."
            notif_type = "CONTRAT"
            priorite = "HAUTE"
            details = {"contrat": contrat_num, "codeOTP": data.get("code")}
        elif event_name == "contrat.signe":
            titre = f"Contrat signé ({contrat_num or ''})".strip()
            msg = f"Le contrat {contrat_num} a bien été signé électroniquement."
            notif_type = "CONTRAT"
            details = {"contrat": contrat_num, "statut": "Signé"}
        elif event_name == "reservation.confirmee":
            titre = f"Réservation #{res_id} confirmée"
            msg = f"Votre réservation #{res_id} du {data.get('dateDebut')} au {data.get('dateFin')} ({data.get('montantEstime')} DT) est confirmée."
            notif_type = "RESERVATION"
            priorite = "HAUTE"
            details = {
                "reservation": f"#{res_id}",
                "periode": f"{data.get('dateDebut')} → {data.get('dateFin')}",
                "montant": f"{data.get('montantEstime')} DT",
            }
        elif event_name == "reservation.annulee":
            titre = f"Réservation #{res_id} annulée"
            msg = f"Réservation #{res_id} annulée ({data.get('motif') or 'CLIENT'}). Frais : {data.get('fraisAnnulation') or 0} DT."
            notif_type = "RESERVATION"
            details = {
                "reservation": f"#{res_id}",
                "motif": data.get("motif") or "CLIENT",
                "frais": f"{data.get('fraisAnnulation') or 0} DT",
            }
        elif event_name == "reservation.surclassee":
            titre = f"Surclassement réservation #{res_id}"
            msg = f"Excellente nouvelle : votre véhicule est surclassé vers {data.get('nouvelleCategorie')} au tarif initial !"
            notif_type = "RESERVATION"
            priorite = "HAUTE"
            details = {"reservation": f"#{res_id}", "categorie": data.get("nouvelleCategorie")}
        elif event_name == "attente.offre":
            titre = "Place libérée en liste d'attente"
            msg = f"Un véhicule #{data.get('vehiculeId')} est disponible du {data.get('dateDebut')} au {data.get('dateFin')}. Intéressé(e) ? Réservez vite !"
            notif_type = "VEHICULE"
            priorite = "HAUTE"
            action_url = "/vehicules"
            action_label = "Réserver ce véhicule"
            details = {
                "vehicule": f"#{data.get('vehiculeId')}",
                "periode": f"{data.get('dateDebut')} → {data.get('dateFin')}",
            }
        elif event_name == "contrat.retard":
            titre = f"Retard contrat {contrat_num or ''}".strip()
            msg = f"Retard de {data.get('joursRetard')} jour(s) sur {contrat_num}. Frais estimés : {data.get('fraisRetardActuels')} DT."
            notif_type = "ALERTE_RETARD"
            priorite = "HAUTE"
            action_url = "/backoffice?tab=reservations"
            action_label = "Traiter le retard"
            details = {
                "contrat": contrat_num,
                "joursRetard": f"{data.get('joursRetard')} j",
                "penalite": f"{data.get('fraisRetardActuels')} DT",
            }
        elif event_name == "flotte.transfert":
            transfert = data.get("transfert") or {}
            titre = "Transfert de véhicule requis"
            msg = f"Véhicule #{transfert.get('vehiculeId')} à transférer de l'agence #{transfert.get('agenceDepartId')} vers #{transfert.get('agenceArriveeId')}."
            notif_type = "FLOTTE"
            priorite = "HAUTE"
            action_url = "/backoffice?tab=agences"
            action_label = "Voir les agences"
            details = {
                "vehicule": f"#{transfert.get('vehiculeId')}",
                "depart": f"Agence #{transfert.get('agenceDepartId')}",
                "arrivee": f"Agence #{transfert.get('agenceArriveeId')}",
            }
        else:
            titre = f"Événement {event_name}"
            msg = json.dumps(data, ensure_ascii=False)
            notif_type = "RESERVATION"

        return {
            "destinataire": destinataire,
            "titre": titre,
            "message": msg,
            "type": notif_type,
            "canal": "RABBITMQ",
            "sourceService": "reservation-service",
            "statut": "NON_LUE",
            "priorite": priorite,
            "actionUrl": action_url,
            "actionLabel": action_label,
            "details": {k: v for k, v in details.items() if v is not None},
        }

    @staticmethod
    def _normalize_plain_event(queue_name: str, raw: str) -> dict[str, Any]:
        text = raw or "(message vide)"
        destinataire = "ALL_ADMINS"
        source = queue_name
        notif_type = "EVENT"
        titre = f"Notification RabbitMQ [{queue_name}]"
        action_url = "/"
        action_label = "Ouvrir DriveAway"
        priorite = "NORMALE"
        details: dict[str, str] = {}

        if "email=" in text:
            for part in text.split("|"):
                token = part.strip()
                if token.lower().startswith("email="):
                    candidate = token.split("=", 1)[1].strip()
                    if "@" in candidate:
                        destinataire = candidate
                        break

        upper = text.upper()
        if any(tag in upper for tag in ("USER_BLOCKED", "USER_ACTIVATED", "KYC_", "ELIGIBILITE_", "PERMIS_")):
            source = "utilisateur-service"
            notif_type = "UTILISATEUR"
            titre = text.split("|", 1)[0].strip().replace("_", " ").title()
            action_url = "/utilisateurs"
            action_label = "Voir mon profil"
        elif "REMISE EN SERVICE" in upper or "IMMOBILISATION" in upper:
            source = "maintenance-service"
            notif_type = "ALERTE_MAINTENANCE"
            destinataire = "admin@driveaway.tn"
            titre = "Remise en service véhicule" if "REMISE EN SERVICE" in upper else "Véhicule immobilisé"
            action_url = "/backoffice?tab=maintenance"
            action_label = "Voir la maintenance"
            priorite = "HAUTE"
        elif "NOUVEAU VÉHICULE" in upper or "NOUVEAU VEHICULE" in upper:
            source = "vehicule-service"
            notif_type = "VEHICULE"
            destinataire = "ALL_CLIENTS"
            titre = "Nouveau véhicule disponible dans la flotte"
            action_url = "/vehicules"
            action_label = "Découvrir ce véhicule"
            priorite = "HAUTE"
        elif "PAIEMENT" in upper or "FACTURE" in upper:
            source = "facturation-service"
            notif_type = "PAIEMENT"
            titre = "Mise à jour paiement & facturation"
            action_url = "/facturation"
            action_label = "Voir mes factures"

        return {
            "destinataire": destinataire,
            "titre": titre,
            "message": text,
            "type": notif_type,
            "canal": "RABBITMQ",
            "sourceService": source,
            "statut": "NON_LUE",
            "priorite": priorite,
            "actionUrl": action_url,
            "actionLabel": action_label,
            "details": details,
        }
