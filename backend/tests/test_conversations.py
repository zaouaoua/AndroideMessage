"""Ouverture, lecture et tri des conversations."""


def test_open_conversation_is_idempotent(client, alice, bob, conversation):
    assert conversation["other_user"] == {"id": bob["id"], "username": "bob"}
    assert conversation["last_message"] is None
    assert conversation["updated_at"] == conversation["created_at"]
    response = client.post(
        "/conversations",
        json = {"user_id": alice["id"]},
        headers = bob["headers"],
    )
    assert response.status_code == 200
    data = response.json()
    assert data["id"] == conversation["id"]
    assert data["other_user"]["username"] == "alice"


def test_open_conversation_with_self(client, alice):
    response = client.post(
        "/conversations",
        json = {"user_id": alice["id"]},
        headers = alice["headers"],
    )
    assert response.status_code == 400


def test_open_conversation_unknown_user(client, alice):
    response = client.post(
        "/conversations",
        json = {"user_id": 9999},
        headers = alice["headers"],
    )
    assert response.status_code == 404


def test_read_conversation(client, alice, bob, carol, conversation):
    path = f"/conversations/{conversation['id']}"
    response = client.get(path, headers = bob["headers"])
    assert response.status_code == 200
    assert response.json()["other_user"]["username"] == "alice"
    assert client.get(path, headers = carol["headers"]).status_code == 404
    response = client.get(path + "/messages", headers = carol["headers"])
    assert response.status_code == 404
    response = client.get("/conversations/9999", headers = bob["headers"])
    assert response.status_code == 404


def test_conversations_sorted_by_last_message(client, alice, bob, carol):
    ids = {}
    for other in (bob, carol):
        response = client.post(
            "/conversations",
            json = {"user_id": other["id"]},
            headers = alice["headers"],
        )
        ids[other["user"]["username"]] = response.json()["id"]
    response = client.post(
        f"/conversations/{ids['bob']}/messages",
        json = {"text": "Salut Bob", "client_id": "c1"},
        headers = alice["headers"],
    )
    assert response.status_code == 201
    response = client.get("/conversations", headers = alice["headers"])
    data = response.json()
    assert [item["id"] for item in data] == [ids["bob"], ids["carol"]]
    assert data[0]["last_message"]["text"] == "Salut Bob"
    assert data[0]["updated_at"] == data[0]["last_message"]["created_at"]
    assert data[1]["last_message"] is None
    response = client.get("/conversations", headers = carol["headers"])
    assert [item["id"] for item in response.json()] == [ids["carol"]]
