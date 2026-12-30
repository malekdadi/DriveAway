import mongomock
import pytest

from app import create_app
from db import NotificationStore


@pytest.fixture()
def client():
    store = NotificationStore(mongo_uri="mongodb://127.0.0.1:27099/", db_name="test_notif_db", mongo_required=False)
    # Guarantee isolated clean collection per test run
    store.client = mongomock.MongoClient()
    store.collection = store.client["test_notif_db"]["notifications"]
    store._ensure_indexes_and_seed()

    app = create_app(enable_eureka=False, enable_rabbitmq=False, store=store)
    app.config["TESTING"] = True
    with app.test_client() as test_client:
        yield test_client


def test_hello_and_actuator_endpoints(client):
    hello_resp = client.get("/api/notifications/hello")
    assert hello_resp.status_code == 200
    assert hello_resp.get_json()["service"] == "notification-service"

    health_resp = client.get("/actuator/health")
    assert health_resp.status_code == 200
    assert health_resp.get_json()["status"] == "UP"

    info_resp = client.get("/actuator/info")
    assert info_resp.status_code == 200
    assert info_resp.get_json()["app"]["name"] == "notification-service"

    docs_resp = client.get("/v3/api-docs")
    assert docs_resp.status_code == 200
    assert "/api/notifications" in docs_resp.get_json()["paths"]


def test_crud_and_stats_flow(client):
    list_resp = client.get("/api/notifications")
    assert list_resp.status_code == 200
    initial_count = len(list_resp.get_json())
    assert initial_count >= 3

    create_resp = client.post(
        "/api/notifications",
        json={
            "destinataire": "achref@driveaway.tn",
            "titre": "Test Postman",
            "message": "Notification MongoDB creee via REST",
            "type": "INFO",
            "canal": "EMAIL",
            "sourceService": "vehicule-service",
        },
    )
    assert create_resp.status_code == 201
    created = create_resp.get_json()
    notif_id = created["id"]
    assert created["statut"] == "NON_LUE"

    patch_resp = client.patch(f"/api/notifications/{notif_id}/lue")
    assert patch_resp.status_code == 200
    assert patch_resp.get_json()["statut"] == "LUE"

    stats_resp = client.get("/api/notifications/stats")
    assert stats_resp.status_code == 200
    assert stats_resp.get_json()["total"] == initial_count + 1

    delete_resp = client.delete(f"/api/notifications/{notif_id}")
    assert delete_resp.status_code == 204
    assert client.get(f"/api/notifications/{notif_id}").status_code == 404


def test_create_validation_requires_message(client):
    resp = client.post("/api/notifications", json={"titre": "Sans message"})
    assert resp.status_code == 400


def test_normalize_reservation_and_plain_user_events():
    from messaging import RabbitMQNotificationWorker

    otp = RabbitMQNotificationWorker._normalize_event(
        "driveaway.notifications",
        '{"evenement":"contrat.signature.code","numeroContrat":"CTR-2026-000001","code":"482910"}',
    )
    assert otp["sourceService"] == "reservation-service"
    assert otp["type"] == "CONTRAT"
    assert "482910" in otp["message"]

    user_ignored = RabbitMQNotificationWorker._normalize_event(
        "notification.user",
        "USER_CREATED | idUser=7 | nom=Sami | email=sami@driveaway.tn | role=CLIENT",
    )
    assert user_ignored is None

    user_evt = RabbitMQNotificationWorker._normalize_event(
        "notification.user",
        "USER_BLOCKED | idUser=7 | email=sami@driveaway.tn",
    )
    assert user_evt["destinataire"] == "sami@driveaway.tn"
    assert user_evt["sourceService"] == "utilisateur-service"
    assert user_evt["type"] == "UTILISATEUR"

    maint_evt = RabbitMQNotificationWorker._normalize_event(
        "notification.user",
        "REMISE EN SERVICE | Véhicule=1 | Immobilisation=4",
    )
    assert maint_evt["destinataire"] == "admin@driveaway.tn"
    assert maint_evt["sourceService"] == "maintenance-service"
    assert maint_evt["type"] == "ALERTE_MAINTENANCE"

    veh_evt = RabbitMQNotificationWorker._normalize_event(
        "notification.user",
        '{"destinataire":"ALL_CLIENTS","titre":"Nouveau véhicule : BMW X5","message":"Si ce modèle vous intéresse...","type":"VEHICULE","sourceService":"vehicule-service","actionUrl":"/vehicules","details":{"vehicule":"BMW X5"}}',
    )
    assert veh_evt["destinataire"] == "ALL_CLIENTS"
    assert veh_evt["type"] == "VEHICULE"
    assert veh_evt["actionUrl"] == "/vehicules"
    assert veh_evt["details"]["vehicule"] == "BMW X5"


def test_user_specific_broadcast_and_mark_all_read(client):
    alice_list = client.get("/api/notifications?destinataire=alice@driveaway.tn&includeBroadcast=true").get_json()
    assert len(alice_list) >= 2
    assert all(n["destinataire"] in ("alice@driveaway.tn", "ALL", "ALL_CLIENTS") for n in alice_list)

    veh_notif = next(n for n in alice_list if n["type"] == "VEHICULE")
    assert veh_notif["statut"] == "NON_LUE"
    assert veh_notif["actionUrl"] == "/vehicules"

    # Alice marks broadcast vehicle alert as read — Bob still sees it as unread!
    read_resp = client.patch(f"/api/notifications/{veh_notif['id']}/lue?lecteur=alice@driveaway.tn")
    assert read_resp.status_code == 200
    assert read_resp.get_json()["statut"] == "LUE"

    bob_list = client.get("/api/notifications?destinataire=bob@driveaway.tn&includeBroadcast=true").get_json()
    bob_veh = next(n for n in bob_list if n["id"] == veh_notif["id"])
    assert bob_veh["statut"] == "NON_LUE"

    # Mark all read for Bob
    mark_all = client.patch("/api/notifications/tout-lire?destinataire=bob@driveaway.tn&includeBroadcast=true")
    assert mark_all.status_code == 200
    assert mark_all.get_json()["updated"] >= 1

    bob_unread = client.get(
        "/api/notifications?destinataire=bob@driveaway.tn&includeBroadcast=true&statut=NON_LUE"
    ).get_json()
    assert bob_unread == []
