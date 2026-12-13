"""Inscription, connexion et recherche d'utilisateurs."""

from tests.conftest import PASSWORD
from tests.conftest import auth_headers


def test_health(client):
    response = client.get("/health")
    assert response.status_code == 200
    assert response.json() == {"status": "ok"}


def test_register_returns_token(client, alice):
    assert alice["token_type"] == "bearer"
    assert alice["user"]["username"] == "alice"
    response = client.get("/users/me", headers = alice["headers"])
    assert response.status_code == 200
    assert response.json() == {"id": alice["id"], "username": "alice"}


def test_register_duplicate_case_insensitive(client, alice):
    response = client.post(
        "/auth/register",
        json = {"username": "ALICE", "password": PASSWORD},
    )
    assert response.status_code == 409
    assert isinstance(response.json()["detail"], str)


def test_register_invalid_username(client):
    for username in ("ab", "avec espace", "x" * 33, "émile"):
        response = client.post(
            "/auth/register",
            json = {"username": username, "password": PASSWORD},
        )
        assert response.status_code == 422, username


def test_register_short_password(client):
    response = client.post(
        "/auth/register",
        json = {"username": "dave", "password": "123"},
    )
    assert response.status_code == 422


def test_login(client, alice):
    response = client.post(
        "/auth/login",
        data = {"username": "alice", "password": PASSWORD},
    )
    assert response.status_code == 200
    data = response.json()
    assert data["user"]["id"] == alice["id"]
    me = client.get("/users/me", headers = auth_headers(data["access_token"]))
    assert me.status_code == 200


def test_login_wrong_password(client, alice):
    response = client.post(
        "/auth/login",
        data = {"username": "alice", "password": "mauvais"},
    )
    assert response.status_code == 401
    assert response.headers["www-authenticate"] == "Bearer"


def test_login_unknown_user(client):
    response = client.post(
        "/auth/login",
        data = {"username": "personne", "password": PASSWORD},
    )
    assert response.status_code == 401


def test_me_requires_token(client):
    assert client.get("/users/me").status_code == 401
    response = client.get("/users/me", headers = auth_headers("invalide"))
    assert response.status_code == 401


def test_search_users(client, register):
    alice = register("alice")
    register("Alicia")
    register("bob")
    register("malice")
    response = client.get(
        "/users",
        params = {"search": "LIC"},
        headers = alice["headers"],
    )
    assert response.status_code == 200
    names = [user["username"] for user in response.json()]
    assert names == ["Alicia", "malice"]


def test_search_users_escapes_wildcards(client, register):
    alice = register("alice")
    register("bob")
    register("a_b")
    response = client.get(
        "/users",
        params = {"search": "_"},
        headers = alice["headers"],
    )
    assert [user["username"] for user in response.json()] == ["a_b"]


def test_search_users_validation(client, alice):
    response = client.get(
        "/users",
        params = {"search": ""},
        headers = alice["headers"],
    )
    assert response.status_code == 422
