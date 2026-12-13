"""Gestion en mémoire des connexions WebSocket."""

from collections.abc import Iterable
from typing import Annotated
from typing import Any

from fastapi import Depends
from fastapi import WebSocket
from fastapi import WebSocketDisconnect
from starlette.requests import HTTPConnection


class ConnectionManager:
    """Associe chaque utilisateur à ses WebSockets ouverts."""

    def __init__(self) -> None:
        self.connections: dict[int, set[WebSocket]] = {}

    def connect(self, user_id: int, websocket: WebSocket) -> None:
        """Enregistre une connexion déjà acceptée."""
        self.connections.setdefault(user_id, set()).add(websocket)

    def disconnect(self, user_id: int, websocket: WebSocket) -> None:
        """Retire une connexion."""
        sockets = self.connections.get(user_id)
        if sockets is None:
            return
        sockets.discard(websocket)
        if not sockets:
            del self.connections[user_id]

    async def send_to_users(
        self,
        user_ids: Iterable[int],
        payload: dict[str, Any],
    ) -> None:
        """Envoie un message JSON à toutes les connexions des utilisateurs."""
        for user_id in set(user_ids):
            for websocket in list(self.connections.get(user_id, ())):
                try:
                    await websocket.send_json(payload)
                except (WebSocketDisconnect, RuntimeError, OSError):
                    self.disconnect(user_id, websocket)


def get_manager(connection: HTTPConnection) -> ConnectionManager:
    """Renvoie le gestionnaire de connexions de l'application."""
    return connection.app.state.manager


ManagerDep = Annotated[ConnectionManager, Depends(get_manager)]
