"""Diffusion en temps réel par WebSocket."""

import pytest
from fastapi import WebSocketDisconnect


def send_text(client, user, conversation, text, client_id):
    response = client.post(
        f"/conversations/{conversation['id']}/messages",
        json = {"text": text, "client_id": client_id},
        headers = user["headers"],
    )
    assert response.status_code == 201
    return response.json()


def test_recipient_and_sender_receive_message(
    client, alice, bob, conversation,
):
    bob_url = f"/ws?token={bob['access_token']}"
    with client.websocket_connect(bob_url) as bob_socket:
        with client.websocket_connect(
            "/ws", headers = alice["headers"],
        ) as alice_socket:
            message = send_text(client, alice, conversation, "Coucou", "w1")
            assert bob_socket.receive_json() == {
                "type": "message.new",
                "message": message,
            }
            assert alice_socket.receive_json() == {
                "type": "message.new",
                "message": message,
            }


def test_ping_pong(client, alice):
    with client.websocket_connect(
        f"/ws?token={alice['access_token']}",
    ) as socket:
        socket.send_text("ping")
        assert socket.receive_text() == "pong"


def test_other_users_do_not_receive(client, alice, carol, conversation):
    with client.websocket_connect(
        f"/ws?token={carol['access_token']}",
    ) as carol_socket:
        send_text(client, alice, conversation, "Privé", "w2")
        carol_socket.send_text("ping")
        assert carol_socket.receive_text() == "pong"


@pytest.mark.parametrize("url", ["/ws", "/ws?token=invalide"])
def test_invalid_token_is_rejected(client, url):
    with pytest.raises(WebSocketDisconnect) as error:
        with client.websocket_connect(url) as socket:
            socket.receive_text()
    assert error.value.code == 1008


def test_disconnect_is_cleaned_up(client, alice, bob, conversation):
    with client.websocket_connect(f"/ws?token={bob['access_token']}"):
        pass
    send_text(client, alice, conversation, "Personne", "w3")
    assert client.app.state.manager.connections == {}
