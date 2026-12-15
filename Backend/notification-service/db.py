from __future__ import annotations

from datetime import datetime, timezone
from typing import Any

from bson import ObjectId
from bson.errors import InvalidId
import mongomock
from pymongo import DESCENDING, MongoClient
from pymongo.collection import Collection
from pymongo.errors import PyMongoError


class NotificationStore:
    """MongoDB persistence layer with automatic in-memory fallback when local mongod is offline."""

    def __init__(self, mongo_uri: str, db_name: str, mongo_required: bool = False) -> None:
        self.mongo_uri = mongo_uri
        self.db_name = db_name
        self.mongo_required = mongo_required
        self.backend_mode = "mongodb"
        self.client, self.collection = self._connect()
        self._ensure_indexes_and_seed()

    def _connect(self) -> tuple[Any, Collection]:
        try:
            client = MongoClient(self.mongo_uri, serverSelectionTimeoutMS=1500)
            client.admin.command("ping")
            db = client[self.db_name]
            return client, db["notifications"]
        except PyMongoError:
            if self.mongo_required:
                raise
            self.backend_mode = "mongomock-fallback"
            client = mongomock.MongoClient()
            db = client[self.db_name]
            return client, db["notifications"]

    def _ensure_indexes_and_seed(self) -> None:
        self.collection.create_index([("createdAt", DESCENDING)])
        self.collection.create_index("sourceService")
        self.collection.create_index("statut")
        if self.collection.count_documents({}) == 0:
            now = datetime.now(timezone.utc).isoformat()
            self.collection.insert_many(
                [
                    {
                        "destinataire": "client@driveaway.tn",
                        "titre": "Reservation confirmee",
                        "message": "Votre Renault Clio (TU-1234-AB) est prete pour le retrait a Tunis-Carthage.",
                        "type": "INFO",
                        "canal": "EMAIL",
                        "sourceService": "reservation-service",
                        "statut": "ENVOYEE",
                        "createdAt": now,
                    },
                    {
                        "destinataire": "facturation@driveaway.tn",
                        "titre": "Paiement enregistre",
                        "message": "Paiement de 435.00 DT confirme sur facture #1.",
                        "type": "PAIEMENT",
                        "canal": "IN_APP",
                        "sourceService": "facturation-service",
                        "statut": "ENVOYEE",
                        "createdAt": now,
                    },
                    {
                        "destinataire": "admin@driveaway.tn",
                        "titre": "Alerte vidange automatique",
                        "message": "Vehicule #1 approche le seuil des 10 000 km : entretien planifie.",
                        "type": "ALERTE_MAINTENANCE",
                        "canal": "RABBITMQ",
                        "sourceService": "maintenance-service",
                        "statut": "NON_LUE",
                        "createdAt": now,
                    },
                ]
            )

    @staticmethod
    def _serialize(doc: dict[str, Any]) -> dict[str, Any]:
        serialized = dict(doc)
        serialized["id"] = str(serialized.pop("_id"))
        return serialized

    @staticmethod
    def _parse_object_id(raw_id: str) -> ObjectId | None:
        try:
            return ObjectId(raw_id)
        except (InvalidId, TypeError):
            return None

    def list_notifications(
        self,
        *,
        notif_type: str | None = None,
        source_service: str | None = None,
        statut: str | None = None,
        destinataire: str | None = None,
    ) -> list[dict[str, Any]]:
        query: dict[str, Any] = {}
        if notif_type:
            query["type"] = notif_type.strip().upper()
        if source_service:
            query["sourceService"] = source_service.strip()
        if statut:
            query["statut"] = statut.strip().upper()
        if destinataire:
            query["destinataire"] = destinataire.strip()

        docs = self.collection.find(query).sort("createdAt", DESCENDING)
        return [self._serialize(doc) for doc in docs]

    def get_by_id(self, raw_id: str) -> dict[str, Any] | None:
        oid = self._parse_object_id(raw_id)
        if oid is None:
            return None
        doc = self.collection.find_one({"_id": oid})
        return self._serialize(doc) if doc else None

    def create(self, payload: dict[str, Any]) -> dict[str, Any]:
        doc = {
            "destinataire": str(payload.get("destinataire") or "client@driveaway.tn").strip(),
            "titre": str(payload.get("titre") or "Notification DriveAway").strip(),
            "message": str(payload["message"]).strip(),
            "type": str(payload.get("type") or "INFO").strip().upper(),
            "canal": str(payload.get("canal") or "IN_APP").strip().upper(),
            "sourceService": str(payload.get("sourceService") or "api-gateway").strip(),
            "statut": str(payload.get("statut") or "NON_LUE").strip().upper(),
            "createdAt": datetime.now(timezone.utc).isoformat(),
        }
        result = self.collection.insert_one(doc)
        doc["_id"] = result.inserted_id
        return self._serialize(doc)

    def mark_as_read(self, raw_id: str) -> dict[str, Any] | None:
        oid = self._parse_object_id(raw_id)
        if oid is None:
            return None
        updated = self.collection.find_one_and_update(
            {"_id": oid},
            {"$set": {"statut": "LUE", "readAt": datetime.now(timezone.utc).isoformat()}},
            return_document=True,
        )
        return self._serialize(updated) if updated else None

    def delete(self, raw_id: str) -> bool:
        oid = self._parse_object_id(raw_id)
        if oid is None:
            return False
        result = self.collection.delete_one({"_id": oid})
        return result.deleted_count > 0

    def stats(self) -> dict[str, Any]:
        total = self.collection.count_documents({})
        unread = self.collection.count_documents({"statut": "NON_LUE"})
        by_source: dict[str, int] = {}
        by_type: dict[str, int] = {}
        for doc in self.collection.find({}):
            src = doc.get("sourceService", "unknown")
            by_source[src] = by_source.get(src, 0) + 1
            ntype = doc.get("type", "INFO")
            by_type[ntype] = by_type.get(ntype, 0) + 1
        return {
            "total": total,
            "nonLues": unread,
            "storageBackend": self.backend_mode,
            "parService": by_source,
            "parType": by_type,
        }
