"""Lecture et envoi des messages d'une conversation."""

import uuid
from http import HTTPStatus
from pathlib import Path
from typing import Annotated
from typing import BinaryIO
from typing import Literal

from fastapi import APIRouter
from fastapi import File
from fastapi import Form
from fastapi import HTTPException
from fastapi import Query
from fastapi import Response
from fastapi import UploadFile
from fastapi import status
from sqlmodel import col
from sqlmodel import select
from starlette.concurrency import run_in_threadpool

from app.db import SessionDep
from app.db import SettingsDep
from app.models import Message
from app.schemas import MessagePublic
from app.schemas import TextMessageCreate
from app.security import CurrentUser
from app.services import create_message
from app.services import find_message_by_client_id
from app.services import get_member_conversation
from app.ws import ManagerDep


router = APIRouter(prefix = "/conversations", tags = ["messages"])

ACCEPTED_MIME_TYPES: dict[str, dict[str, str]] = {
    "image": {
        "image/jpeg": "jpg",
        "image/png": "png",
        "image/webp": "webp",
    },
    "audio": {
        "audio/mp4": "m4a",
        "audio/x-m4a": "m4a",
        "audio/m4a": "m4a",
        "audio/aac": "aac",
        "audio/mpeg": "mp3",
        "audio/ogg": "ogg",
    },
}
CHUNK_SIZE = 1024 * 1024


class UploadTooLargeError(Exception):
    """Le fichier envoyé dépasse la taille autorisée."""


def copy_limited(source: BinaryIO, destination: Path, max_bytes: int) -> None:
    """Copie par morceaux ; lève UploadTooLargeError au-delà de max_bytes."""
    total = 0
    with destination.open("xb") as output:
        while chunk := source.read(CHUNK_SIZE):
            total += len(chunk)
            if total > max_bytes:
                raise UploadTooLargeError
            output.write(chunk)


@router.get(
    "/{conversation_id}/messages",
    response_model = list[MessagePublic],
)
async def list_messages(
    conversation_id: int,
    user: CurrentUser,
    session: SessionDep,
    before: int | None = None,
    after: int | None = None,
    limit: Annotated[int, Query(ge = 1, le = 100)] = 50,
) -> list[MessagePublic]:
    """Messages par id croissant (voir docs/api.md pour la pagination)."""
    await get_member_conversation(session, conversation_id, user)
    statement = select(Message).where(
        Message.conversation_id == conversation_id,
    )
    if before is not None:
        statement = statement.where(col(Message.id) < before)
    if after is not None:
        statement = statement.where(col(Message.id) > after)
        statement = statement.order_by(col(Message.id).asc())
    else:
        statement = statement.order_by(col(Message.id).desc())
    result = await session.exec(statement.limit(limit))
    items = sorted(result.all(), key = lambda message: message.id)
    return [MessagePublic.from_message(item) for item in items]


@router.post(
    "/{conversation_id}/messages",
    status_code = status.HTTP_201_CREATED,
    response_model = MessagePublic,
)
async def send_text_message(
    conversation_id: int,
    data: TextMessageCreate,
    user: CurrentUser,
    session: SessionDep,
    manager: ManagerDep,
    response: Response,
) -> MessagePublic:
    """Envoie un message texte (idempotent grâce à client_id)."""
    conversation = await get_member_conversation(
        session, conversation_id, user,
    )
    existing = await find_message_by_client_id(
        session, user.id, data.client_id,
    )
    if existing is not None:
        response.status_code = status.HTTP_200_OK
        return MessagePublic.from_message(existing)
    message = Message(
        conversation_id = conversation.id,
        sender_id = user.id,
        kind = "text",
        text = data.text,
        client_id = data.client_id,
    )
    message, created = await create_message(
        session, manager, conversation, message,
    )
    if not created:
        response.status_code = status.HTTP_200_OK
    return MessagePublic.from_message(message)


@router.post(
    "/{conversation_id}/messages/media",
    status_code = status.HTTP_201_CREATED,
    response_model = MessagePublic,
)
async def send_media_message(
    conversation_id: int,
    user: CurrentUser,
    session: SessionDep,
    settings: SettingsDep,
    manager: ManagerDep,
    response: Response,
    kind: Annotated[Literal["image", "audio"], Form()],
    client_id: Annotated[str, Form(min_length = 1, max_length = 64)],
    file: Annotated[UploadFile, File()],
    duration_ms: Annotated[int | None, Form(ge = 0)] = None,
) -> MessagePublic:
    """Envoie une photo ou un message vocal (multipart)."""
    conversation = await get_member_conversation(
        session, conversation_id, user,
    )
    existing = await find_message_by_client_id(session, user.id, client_id)
    if existing is not None:
        response.status_code = status.HTTP_200_OK
        return MessagePublic.from_message(existing)
    mime = (file.content_type or "").split(";")[0].strip().lower()
    extension = ACCEPTED_MIME_TYPES[kind].get(mime)
    if extension is None:
        raise HTTPException(
            status_code = HTTPStatus.UNSUPPORTED_MEDIA_TYPE,
            detail = f"Type de fichier non accepté pour « {kind} » : "
                     f"{mime or 'inconnu'}",
        )
    file_name = f"{uuid.uuid4()}.{extension}"
    destination = settings.media_dir / file_name
    try:
        await file.seek(0)
        await run_in_threadpool(
            copy_limited, file.file, destination, settings.max_upload_bytes,
        )
        message = Message(
            conversation_id = conversation.id,
            sender_id = user.id,
            kind = kind,
            media_file = file_name,
            media_mime = mime,
            duration_ms = duration_ms if kind == "audio" else None,
            client_id = client_id,
        )
        message, created = await create_message(
            session, manager, conversation, message,
        )
    except UploadTooLargeError:
        destination.unlink(missing_ok = True)
        limit_mb = settings.max_upload_bytes / (1024 * 1024)
        raise HTTPException(
            status_code = HTTPStatus.REQUEST_ENTITY_TOO_LARGE,
            detail = f"Fichier trop volumineux (maximum {limit_mb:g} Mo)",
        )
    except BaseException:
        destination.unlink(missing_ok = True)
        raise
    if not created:
        destination.unlink(missing_ok = True)
        response.status_code = status.HTTP_200_OK
    return MessagePublic.from_message(message)
