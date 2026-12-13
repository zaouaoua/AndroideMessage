"""Messages texte : envoi, idempotence et pagination."""


def messages_path(conversation: dict) -> str:
    return f"/conversations/{conversation['id']}/messages"


def send(client, user, conversation, text, client_id):
    return client.post(
        messages_path(conversation),
        json = {"text": text, "client_id": client_id},
        headers = user["headers"],
    )


def test_send_text_message(client, alice, bob, conversation):
    response = send(client, alice, conversation, "Bonjour", "uuid-1")
    assert response.status_code == 201
    message = response.json()
    assert message["conversation_id"] == conversation["id"]
    assert message["sender_id"] == alice["id"]
    assert message["kind"] == "text"
    assert message["text"] == "Bonjour"
    assert message["media_url"] is None
    assert message["media_mime"] is None
    assert message["duration_ms"] is None
    assert message["client_id"] == "uuid-1"
    assert message["created_at"] > 1_700_000_000_000
    response = client.get(
        messages_path(conversation), headers = bob["headers"],
    )
    assert response.json() == [message]


def test_send_text_is_idempotent(client, alice, bob, conversation):
    first = send(client, alice, conversation, "Bonjour", "uuid-1")
    second = send(client, alice, conversation, "Bonjour", "uuid-1")
    assert second.status_code == 200
    assert second.json() == first.json()
    other = send(client, bob, conversation, "Salut", "uuid-1")
    assert other.status_code == 201
    response = client.get(
        messages_path(conversation), headers = alice["headers"],
    )
    assert len(response.json()) == 2


def test_send_text_validation(client, alice, conversation):
    assert send(client, alice, conversation, "", "c").status_code == 422
    response = send(client, alice, conversation, "x" * 4001, "c")
    assert response.status_code == 422
    response = send(client, alice, conversation, "ok", "c" * 65)
    assert response.status_code == 422


def test_send_to_foreign_conversation(client, carol, conversation):
    response = send(client, carol, conversation, "Intrus", "c")
    assert response.status_code == 404


def test_pagination(client, alice, bob, conversation):
    ids = []
    for index in range(10):
        response = send(client, alice, conversation, f"m{index}", f"c{index}")
        ids.append(response.json()["id"])
    path = messages_path(conversation)

    def fetch(**params):
        response = client.get(path, params = params, headers = bob["headers"])
        assert response.status_code == 200
        return [item["id"] for item in response.json()]

    assert fetch() == ids
    assert fetch(limit = 3) == ids[-3:]
    assert fetch(before = ids[5], limit = 3) == ids[2:5]
    assert fetch(before = ids[2], limit = 3) == ids[:2]
    assert fetch(after = ids[5], limit = 3) == ids[6:9]
    assert fetch(after = ids[-1]) == []
    assert fetch(after = ids[1], before = ids[4]) == ids[2:4]
    response = client.get(
        path, params = {"limit": 101}, headers = bob["headers"],
    )
    assert response.status_code == 422
