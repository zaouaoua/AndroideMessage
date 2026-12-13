"""WebSocket de notification en temps réel."""

from fastapi import APIRouter
from fastapi import WebSocket
from fastapi import WebSocketDisconnect
from fastapi import status

from app.security import get_user_from_token


router = APIRouter(tags = ["temps réel"])


def extract_token(websocket: WebSocket) -> str | None:
    """Lit le jeton dans ?token= ou dans l'en-tête Authorization."""
    token = websocket.query_params.get("token")
    if token:
        return token
    header = websocket.headers.get("authorization", "")
    scheme, _, credentials = header.partition(" ")
    if scheme.lower() == "bearer" and credentials:
        return credentials.strip()
    return None


@router.websocket("/ws")
async def websocket_endpoint(websocket: WebSocket) -> None:
    """Pousse {"type": "message.new", ...} ; répond pong à ping."""
    state = websocket.app.state
    token = extract_token(websocket)
    user_id = None
    if token is not None:
        async with state.sessionmaker() as session:
            user = await get_user_from_token(session, token, state.settings)
            if user is not None:
                user_id = user.id
    if user_id is None:
        await websocket.close(code = status.WS_1008_POLICY_VIOLATION)
        return
    await websocket.accept()
    state.manager.connect(user_id, websocket)
    try:
        while True:
            text = await websocket.receive_text()
            if text == "ping":
                await websocket.send_text("pong")
    except WebSocketDisconnect:
        pass
    finally:
        state.manager.disconnect(user_id, websocket)
