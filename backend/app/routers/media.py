"""Lecture des photos et des messages vocaux."""

from fastapi import APIRouter
from fastapi import HTTPException
from fastapi import status
from fastapi.responses import FileResponse

from app.db import SessionDep
from app.db import SettingsDep
from app.models import Message
from app.security import CurrentUser
from app.services import get_member_conversation


router = APIRouter(prefix = "/media", tags = ["médias"])


@router.get("/{message_id}", response_class = FileResponse)
async def read_media(
    message_id: int,
    user: CurrentUser,
    session: SessionDep,
    settings: SettingsDep,
) -> FileResponse:
    """Renvoie le fichier d'un message (requêtes Range acceptées)."""
    not_found = HTTPException(
        status_code = status.HTTP_404_NOT_FOUND,
        detail = "Média introuvable",
    )
    message = await session.get(Message, message_id)
    if message is None or message.media_file is None:
        raise not_found
    await get_member_conversation(session, message.conversation_id, user)
    path = settings.media_dir / message.media_file
    if not path.is_file():
        raise not_found
    return FileResponse(path, media_type = message.media_mime)
