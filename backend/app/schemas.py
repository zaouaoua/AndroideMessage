"""Schémas d'entrée et de sortie de l'API (voir docs/api.md)."""

from typing import Literal

from pydantic import BaseModel
from pydantic import Field

from app.models import Message
from app.models import User


USERNAME_PATTERN = r"^[A-Za-z0-9_.-]+$"


class UserCreate(BaseModel):
    """Données d'inscription."""

    username: str = Field(
        min_length = 3,
        max_length = 32,
        pattern = USERNAME_PATTERN,
    )
    password: str = Field(min_length = 6, max_length = 128)


class UserPublic(BaseModel):
    """Utilisateur tel que vu par les autres."""

    id: int
    username: str

    @classmethod
    def from_user(cls, user: User) -> "UserPublic":
        """Construit le schéma depuis la table."""
        return cls(id = user.id, username = user.username)


class TokenResponse(BaseModel):
    """Réponse d'inscription ou de connexion."""

    access_token: str
    token_type: str = "bearer"
    user: UserPublic


class ConversationCreate(BaseModel):
    """Demande d'ouverture d'une conversation."""

    user_id: int


class TextMessageCreate(BaseModel):
    """Envoi d'un message texte."""

    text: str = Field(min_length = 1, max_length = 4000)
    client_id: str = Field(min_length = 1, max_length = 64)


class MessagePublic(BaseModel):
    """Message tel que renvoyé par l'API et le WebSocket."""

    id: int
    conversation_id: int
    sender_id: int
    kind: Literal["text", "image", "audio"]
    text: str | None
    media_url: str | None
    media_mime: str | None
    duration_ms: int | None
    client_id: str
    created_at: int

    @classmethod
    def from_message(cls, message: Message) -> "MessagePublic":
        """Construit le schéma depuis la table."""
        media_url = None
        if message.media_file is not None:
            media_url = f"/media/{message.id}"
        return cls(
            id = message.id,
            conversation_id = message.conversation_id,
            sender_id = message.sender_id,
            kind = message.kind,
            text = message.text,
            media_url = media_url,
            media_mime = message.media_mime,
            duration_ms = message.duration_ms,
            client_id = message.client_id,
            created_at = message.created_at,
        )


class ConversationPublic(BaseModel):
    """Conversation vue par l'utilisateur connecté."""

    id: int
    other_user: UserPublic
    last_message: MessagePublic | None
    updated_at: int
    created_at: int
