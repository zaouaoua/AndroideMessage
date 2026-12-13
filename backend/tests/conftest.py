"""Fixtures communes : configuration, client et utilisateurs."""

from collections.abc import Callable
from collections.abc import Iterator

import pytest
from fastapi.testclient import TestClient

from app.config import Settings
from app.main import create_app


PASSWORD = "motdepasse"


@pytest.fixture
def settings(tmp_path) -> Settings:
    """Configuration isolée dans un dossier temporaire."""
    return Settings(
        secret_key = "test-secret-key-0123456789",
        data_dir = tmp_path,
    )


@pytest.fixture
def client(settings) -> Iterator[TestClient]:
    """Client de test avec lifespan démarré."""
    with TestClient(create_app(settings)) as client:
        yield client


def auth_headers(token: str) -> dict[str, str]:
    """En-têtes d'authentification Bearer."""
    return {"Authorization": f"Bearer {token}"}


@pytest.fixture
def register(client) -> Callable[[str], dict]:
    """Inscrit un utilisateur ; renvoie la réponse et ses en-têtes."""

    def register_user(username: str, password: str = PASSWORD) -> dict:
        response = client.post(
            "/auth/register",
            json = {"username": username, "password": password},
        )
        assert response.status_code == 201, response.text
        data = response.json()
        data["headers"] = auth_headers(data["access_token"])
        data["id"] = data["user"]["id"]
        return data

    return register_user


@pytest.fixture
def alice(register) -> dict:
    return register("alice")


@pytest.fixture
def bob(register) -> dict:
    return register("bob")


@pytest.fixture
def carol(register) -> dict:
    return register("carol")


@pytest.fixture
def conversation(client, alice, bob) -> dict:
    """Conversation entre alice et bob."""
    response = client.post(
        "/conversations",
        json = {"user_id": bob["id"]},
        headers = alice["headers"],
    )
    assert response.status_code == 200, response.text
    return response.json()
