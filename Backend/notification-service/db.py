from __future__ import annotations

from datetime import datetime, timezone
import re
from typing import Any

from bson import ObjectId
from bson.errors import InvalidId
import mongomock
from pymongo import DESCENDING, MongoClient
from pymongo.collection import Collection
from pymongo.errors import PyMongoError

BROADCAST_TARGETS = ("ALL", "ALL_CLIENTS")
ADMIN_TARGETS = ("ALL", "ALL_ADMINS", "admin@driveaway.tn")


def _default_enrichment(doc: dict[str, Any]) -> tuple[str, str, str]:
    """Return sensible (actionUrl, actionLabel, priorite) defaults for any notification."""
    ntype = str(doc.get("type") or "INFO").upper()
    source = str(doc.get("sourceService") or "").lower()

    if ntype in {"VEHICULE", "NOUVEAU_VEHICULE", "FLOTTE"} or "vehicule" in source:
        return "/vehicules", "Découvrir ce véhicule", "HAUTE"
    if ntype in {"RESERVATION", "CONTRAT"} or "reservation" in source:
        return "/reservations", "Voir mes réservations", "HAUTE" if ntype == "CONTRAT" else "NORMALE"
    if ntype in {"PAIEMENT", "FACTURE", "FACTURATION"} or "facturation" in source:
        return "/facturation", "Consulter mes factures", "NORMALE"
    if ntype in {"AGENCE", "ALERTE_AGENCE"} or "agence" in source:
        return "/agences", "Voir nos agences", "HAUTE" if ntype == "ALERTE_AGENCE" else "NORMALE"
    if ntype in {"ALERTE_MAINTENANCE", "MAINTENANCE"} or "maintenance" in source:
        return "/backoffice?tab=maintenance", "Voir la maintenance", "HAUTE"
    if ntype == "ALERTE_RETARD":
        return "/backoffice?tab=reservations", "Gérer les retards", "HAUTE"
    if ntype == "UTILISATEUR" or "utilisateur" in source:
        return "/utilisateurs", "Mon profil", "NORMALE"
    return "/", "Ouvrir DriveAway", "NORMALE"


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
        self.collection.create_index("destinataire")
        if self.collection.count_documents({}) == 0:
            now = datetime.now(timezone.utc).isoformat()
            self.collection.insert_many(
                [
                    {
                        "destinataire": "ALL_CLIENTS",
                        "titre": "Nouveau véhicule ajouté : Mercedes-Benz Classe E",
                        "message": (
                            "Un nouveau véhicule Mercedes-Benz Classe E 2025 (Berline Premium, boîte auto) "
                            "vient d'arriver dans notre flotte. Si ce modèle vous intéresse, consultez sa fiche "
                            "et réservez-le dès maintenant !"
                        ),
                        "type": "VEHICULE",
                        "canal": "IN_APP",
                        "sourceService": "vehicule-service",
                        "statut": "NON_LUE",
                        "priorite": "HAUTE",
                        "actionUrl": "/vehicules",
                        "actionLabel": "Découvrir ce véhicule",
                        "details": {
                            "vehicule": "Mercedes-Benz Classe E",
                            "categorie": "Berline Premium",
                            "disponibilite": "Disponible immédiatement",
                            "agence": "Tunis-Carthage & La Marsa",
                        },
                        "readBy": [],
                        "createdAt": now,
                    },
                    {
                        "destinataire": "ALL_CLIENTS",
                        "titre": "Nouveau SUV disponible : Range Rover Sport",
                        "message": (
                            "Bonne nouvelle pour les amateurs de confort : le Range Rover Sport est désormais "
                            "disponible à la location avec retour inter-villes autorisé. Intéressé(e) ?"
                        ),
                        "type": "VEHICULE",
                        "canal": "IN_APP",
                        "sourceService": "vehicule-service",
                        "statut": "NON_LUE",
                        "priorite": "NORMALE",
                        "actionUrl": "/vehicules",
                        "actionLabel": "Voir le SUV",
                        "details": {
                            "vehicule": "Range Rover Sport",
                            "categorie": "SUV Luxe",
                            "retourInterVilles": "Autorisé",
                        },
                        "readBy": [],
                        "createdAt": now,
                    },
                    {
                        "destinataire": "client@driveaway.tn",
                        "titre": "Réservation confirmée — Renault Clio",
                        "message": (
                            "Votre Renault Clio (TU-1234-AB) est prête pour le retrait au guichet "
                            "Tunis-Carthage (Terminal 1, Hall Arrivées)."
                        ),
                        "type": "RESERVATION",
                        "canal": "EMAIL",
                        "sourceService": "reservation-service",
                        "statut": "NON_LUE",
                        "priorite": "HAUTE",
                        "actionUrl": "/reservations",
                        "actionLabel": "Voir ma réservation",
                        "details": {
                            "vehicule": "Renault Clio (TU-1234-AB)",
                            "agence": "Tunis-Carthage — Terminal 1",
                            "statut": "Confirmée",
                        },
                        "createdAt": now,
                    },
                    {
                        "destinataire": "client@driveaway.tn",
                        "titre": "Paiement confirmé — Facture #1",
                        "message": (
                            "Votre paiement de 435.00 DT sur la facture #1 a bien été enregistré. "
                            "Votre reçu PDF est téléchargeable depuis votre espace facturation."
                        ),
                        "type": "PAIEMENT",
                        "canal": "IN_APP",
                        "sourceService": "facturation-service",
                        "statut": "ENVOYEE",
                        "priorite": "NORMALE",
                        "actionUrl": "/facturation",
                        "actionLabel": "Télécharger la facture",
                        "details": {
                            "montant": "435.00 DT",
                            "reference": "Facture #1",
                            "statut": "Payée",
                        },
                        "createdAt": now,
                    },
                    {
                        "destinataire": "ALL_CLIENTS",
                        "titre": "Réseau étendu : 12 agences ouvertes en Tunisie",
                        "message": (
                            "Retirez et restituez votre véhicule dans 12 agences (Tunis, La Marsa, Sousse, "
                            "Hammamet, Sfax, Djerba...) et suivez la flotte en temps réel sur notre carte GPS."
                        ),
                        "type": "AGENCE",
                        "canal": "IN_APP",
                        "sourceService": "agence-service",
                        "statut": "NON_LUE",
                        "priorite": "NORMALE",
                        "actionUrl": "/agences",
                        "actionLabel": "Explorer la carte GPS",
                        "details": {
                            "agencesActives": "10 agences actives",
                            "pointsRetrait": "17 points actifs",
                            "service": "Ouvert 24h/24 à Tunis-Carthage",
                        },
                        "readBy": [],
                        "createdAt": now,
                    },
                    {
                        "destinataire": "admin@driveaway.tn",
                        "titre": "Alerte vidange automatique — Véhicule #1",
                        "message": (
                            "Le véhicule #1 approche le seuil des 10 000 km : une intervention d'entretien "
                            "préventif a été planifiée automatiquement."
                        ),
                        "type": "ALERTE_MAINTENANCE",
                        "canal": "RABBITMQ",
                        "sourceService": "maintenance-service",
                        "statut": "NON_LUE",
                        "priorite": "HAUTE",
                        "actionUrl": "/backoffice?tab=maintenance",
                        "actionLabel": "Ouvrir la maintenance",
                        "details": {
                            "vehicule": "Véhicule #1",
                            "seuil": "10 000 km",
                            "action": "Vidange préventive",
                        },
                        "createdAt": now,
                    },
                ]
            )

    @staticmethod
    def _is_broadcast(destinataire: Any) -> bool:
        return str(destinataire or "").strip().upper() in {"ALL", "ALL_CLIENTS", "ALL_ADMINS"}

    @classmethod
    def _serialize(cls, doc: dict[str, Any], *, viewer_email: str | None = None) -> dict[str, Any]:
        serialized = dict(doc)
        serialized["id"] = str(serialized.pop("_id"))

        default_url, default_label, default_priority = _default_enrichment(serialized)
        serialized.setdefault("actionUrl", default_url)
        serialized.setdefault("actionLabel", default_label)
        serialized.setdefault("priorite", default_priority)
        if not isinstance(serialized.get("details"), dict):
            serialized["details"] = {}

        is_broadcast = cls._is_broadcast(serialized.get("destinataire"))
        serialized["broadcast"] = is_broadcast

        read_by = serialized.pop("readBy", None)
        serialized.pop("clearedBy", None)
        if is_broadcast and viewer_email:
            normalized_viewer = viewer_email.strip().lower()
            readers = {str(r).strip().lower() for r in (read_by or [])}
            if normalized_viewer in readers or serialized.get("statut") == "LUE":
                serialized["statut"] = "LUE"
            else:
                serialized["statut"] = "NON_LUE"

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
        include_broadcast: bool = False,
        viewer_role: str | None = None,
    ) -> list[dict[str, Any]]:
        query: dict[str, Any] = {}
        if notif_type:
            query["type"] = notif_type.strip().upper()
        if source_service:
            query["sourceService"] = source_service.strip()

        viewer_email: str | None = None
        if destinataire:
            clean_dest = destinataire.strip()
            viewer_email = clean_dest
            role_upper = str(viewer_role or "").strip().upper()
            targets = list(ADMIN_TARGETS) if role_upper == "ADMIN" else list(BROADCAST_TARGETS)
            if include_broadcast:
                query["$and"] = [
                    {
                        "$or": [
                            {"destinataire": {"$regex": f"^{re.escape(clean_dest)}$", "$options": "i"}},
                            {"destinataire": {"$in": targets}},
                        ]
                    },
                    {"clearedBy": {"$ne": clean_dest.lower()}},
                ]
            else:
                query["destinataire"] = clean_dest

        if statut and not include_broadcast:
            query["statut"] = statut.strip().upper()

        docs = self.collection.find(query).sort("createdAt", DESCENDING)
        items = [
            self._serialize(doc, viewer_email=viewer_email if include_broadcast else None)
            for doc in docs
            if not str(doc.get("titre") or "").upper().startswith("USER_CREATED")
            and not str(doc.get("message") or "").upper().startswith("USER_CREATED")
        ]

        if statut and include_broadcast:
            wanted = statut.strip().upper()
            items = [item for item in items if item.get("statut") == wanted]

        return items

    def get_by_id(self, raw_id: str) -> dict[str, Any] | None:
        oid = self._parse_object_id(raw_id)
        if oid is None:
            return None
        doc = self.collection.find_one({"_id": oid})
        return self._serialize(doc) if doc else None

    def create(self, payload: dict[str, Any]) -> dict[str, Any]:
        dest = str(payload.get("destinataire") or "client@driveaway.tn").strip()
        base_doc: dict[str, Any] = {
            "destinataire": dest,
            "titre": str(payload.get("titre") or "Notification DriveAway").strip(),
            "message": str(payload["message"]).strip(),
            "type": str(payload.get("type") or "INFO").strip().upper(),
            "canal": str(payload.get("canal") or "IN_APP").strip().upper(),
            "sourceService": str(payload.get("sourceService") or "api-gateway").strip(),
            "statut": str(payload.get("statut") or "NON_LUE").strip().upper(),
            "createdAt": datetime.now(timezone.utc).isoformat(),
        }

        default_url, default_label, default_priority = _default_enrichment(base_doc)
        base_doc["actionUrl"] = str(payload.get("actionUrl") or default_url).strip()
        base_doc["actionLabel"] = str(payload.get("actionLabel") or default_label).strip()
        base_doc["priorite"] = str(payload.get("priorite") or default_priority).strip().upper()
        if isinstance(payload.get("details"), dict):
            base_doc["details"] = {
                str(k): str(v) for k, v in payload["details"].items() if v is not None and str(v).strip()
            }
        else:
            base_doc["details"] = {}

        if self._is_broadcast(dest):
            base_doc["readBy"] = []
            base_doc["clearedBy"] = []

        result = self.collection.insert_one(base_doc)
        base_doc["_id"] = result.inserted_id
        return self._serialize(base_doc)

    def mark_as_read(self, raw_id: str, *, lecteur: str | None = None) -> dict[str, Any] | None:
        oid = self._parse_object_id(raw_id)
        if oid is None:
            return None

        existing = self.collection.find_one({"_id": oid})
        if not existing:
            return None

        if self._is_broadcast(existing.get("destinataire")) and lecteur:
            clean_reader = lecteur.strip().lower()
            updated = self.collection.find_one_and_update(
                {"_id": oid},
                {"$addToSet": {"readBy": clean_reader}},
                return_document=True,
            )
            return self._serialize(updated, viewer_email=clean_reader) if updated else None

        updated = self.collection.find_one_and_update(
            {"_id": oid},
            {"$set": {"statut": "LUE", "readAt": datetime.now(timezone.utc).isoformat()}},
            return_document=True,
        )
        return self._serialize(updated) if updated else None

    def mark_all_as_read(
        self,
        *,
        destinataire: str | None = None,
        include_broadcast: bool = False,
        viewer_role: str | None = None,
    ) -> int:
        now = datetime.now(timezone.utc).isoformat()
        modified = 0
        if destinataire:
            clean_dest = destinataire.strip()
            role_upper = str(viewer_role or "").strip().upper()
            targets = list(ADMIN_TARGETS) if role_upper == "ADMIN" else list(BROADCAST_TARGETS)
            res_direct = self.collection.update_many(
                {
                    "destinataire": {"$regex": f"^{re.escape(clean_dest)}$", "$options": "i"},
                    "statut": {"$ne": "LUE"},
                },
                {"$set": {"statut": "LUE", "readAt": now}},
            )
            modified += res_direct.modified_count
            if include_broadcast:
                res_broadcast = self.collection.update_many(
                    {
                        "destinataire": {"$in": targets},
                        "readBy": {"$ne": clean_dest.lower()},
                    },
                    {"$addToSet": {"readBy": clean_dest.lower()}},
                )
                modified += res_broadcast.modified_count
        else:
            res_all = self.collection.update_many(
                {"statut": {"$ne": "LUE"}},
                {"$set": {"statut": "LUE", "readAt": now}},
            )
            modified += res_all.modified_count
        return modified

    def clear_all_for_user(
        self,
        *,
        destinataire: str | None = None,
        include_broadcast: bool = True,
        viewer_role: str | None = None,
    ) -> int:
        removed = 0
        if destinataire:
            clean_dest = destinataire.strip()
            role_upper = str(viewer_role or "").strip().upper()
            targets = list(ADMIN_TARGETS) if role_upper == "ADMIN" else list(BROADCAST_TARGETS)
            res_direct = self.collection.delete_many(
                {"destinataire": {"$regex": f"^{re.escape(clean_dest)}$", "$options": "i"}}
            )
            removed += res_direct.deleted_count
            if include_broadcast:
                res_broadcast = self.collection.update_many(
                    {
                        "destinataire": {"$in": targets},
                        "clearedBy": {"$ne": clean_dest.lower()},
                    },
                    {"$addToSet": {"clearedBy": clean_dest.lower()}},
                )
                removed += res_broadcast.modified_count
        else:
            res_all = self.collection.delete_many({})
            removed += res_all.deleted_count
        return removed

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
