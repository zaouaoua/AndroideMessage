"""Envoi et lecture des photos et des messages vocaux."""

import os

FAKE_JPEG = b"\xff\xd8\xff\xe0" + os.urandom(5000) + b"\xff\xd9"


def upload(client, user, conversation, content, mime, kind = "image",
           client_id = "media-1", duration_ms = None):
    data = {"kind": kind, "client_id": client_id}
    if duration_ms is not None:
        data["duration_ms"] = str(duration_ms)
    return client.post(
        f"/conversations/{conversation['id']}/messages/media",
        data = data,
        files = {"file": ("fichier", content, mime)},
        headers = user["headers"],
    )


def test_upload_and_read_image(client, settings, alice, bob, conversation):
    response = upload(client, alice, conversation, FAKE_JPEG, "image/jpeg")
    assert response.status_code == 201, response.text
    message = response.json()
    assert message["kind"] == "image"
    assert message["text"] is None
    assert message["media_mime"] == "image/jpeg"
    assert message["media_url"] == f"/media/{message['id']}"
    stored = list(settings.media_dir.iterdir())
    assert len(stored) == 1
    assert stored[0].suffix == ".jpg"
    response = client.get(message["media_url"], headers = bob["headers"])
    assert response.status_code == 200
    assert response.headers["content-type"] == "image/jpeg"
    assert response.content == FAKE_JPEG


def test_media_range_request(client, alice, conversation):
    message = upload(
        client, alice, conversation, FAKE_JPEG, "image/jpeg",
    ).json()
    headers = dict(alice["headers"], Range = "bytes=0-9")
    response = client.get(message["media_url"], headers = headers)
    assert response.status_code == 206
    assert response.content == FAKE_JPEG[:10]


def test_upload_audio_with_duration(client, alice, conversation):
    response = upload(
        client, alice, conversation, b"audio" * 100, "audio/mp4",
        kind = "audio", duration_ms = 3200,
    )
    assert response.status_code == 201, response.text
    message = response.json()
    assert message["kind"] == "audio"
    assert message["duration_ms"] == 3200
    assert message["media_mime"] == "audio/mp4"


def test_upload_is_idempotent(client, settings, alice, conversation):
    first = upload(client, alice, conversation, FAKE_JPEG, "image/jpeg")
    second = upload(client, alice, conversation, FAKE_JPEG, "image/jpeg")
    assert first.status_code == 201
    assert second.status_code == 200
    assert second.json() == first.json()
    assert len(list(settings.media_dir.iterdir())) == 1


def test_upload_rejects_wrong_mime(client, settings, alice, conversation):
    response = upload(client, alice, conversation, b"%PDF", "application/pdf")
    assert response.status_code == 415
    response = upload(
        client, alice, conversation, FAKE_JPEG, "image/jpeg", kind = "audio",
    )
    assert response.status_code == 415
    assert list(settings.media_dir.iterdir()) == []


def test_upload_too_large(client, settings, alice, conversation):
    settings.max_upload_bytes = 1000
    response = upload(client, alice, conversation, FAKE_JPEG, "image/jpeg")
    assert response.status_code == 413
    assert isinstance(response.json()["detail"], str)
    assert list(settings.media_dir.iterdir()) == []
    response = client.get(
        f"/conversations/{conversation['id']}/messages",
        headers = alice["headers"],
    )
    assert response.json() == []


def test_media_forbidden_for_non_member(client, alice, carol, conversation):
    message = upload(
        client, alice, conversation, FAKE_JPEG, "image/jpeg",
    ).json()
    response = client.get(message["media_url"], headers = carol["headers"])
    assert response.status_code == 404
    assert client.get(message["media_url"]).status_code == 401


def test_text_message_has_no_media(client, alice, conversation):
    message = client.post(
        f"/conversations/{conversation['id']}/messages",
        json = {"text": "Salut", "client_id": "t1"},
        headers = alice["headers"],
    ).json()
    response = client.get(
        f"/media/{message['id']}", headers = alice["headers"],
    )
    assert response.status_code == 404
