"""Tables SQLModel : utilisateurs, conversations et messages."""

import time

from sqlalchemy import Index
from sqlalchemy import text
from sqlmodel import Field
from sqlmodel import SQLModel
from sqlmodel import UniqueConstraint


def now_ms() -> int:
    """Renvoie l'heure courante en millisecondes depuis l'epoch."""
    return time.time_ns() // 1_000_000


class User(SQLModel, table = True):
    """Compte utilisateur (pseudo unique sans tenir compte de la casse)."""

    __table_args__ = (
        Index("uq_user_username_lower", text("lower(username)"),
              unique = True),
    )

    id: int | None = Field(default = None, primary_key = True)
    username: str = Field(max_length = 32, unique = True, index = True)
    password_hash: str
    created_at: int = Field(default_factory = now_ms)


class Conversation(SQLModel, table = True):
    """Conversation 1-à-1, avec toujours user_a_id < user_b_id."""

    __table_args__ = (UniqueConstraint("user_a_id", "user_b_id"),)

    id: int | None = Field(default = None, primary_key = True)
    user_a_id: int = Field(foreign_key = "user.id")
    user_b_id: int = Field(foreign_key = "user.id")
    last_message_id: int | None = None
    updated_at: int = Field(default_factory = now_ms, index = True)
    created_at: int = Field(default_factory = now_ms)


class Message(SQLModel, table = True):
    """Message texte, photo ou vocal."""

    __table_args__ = (UniqueConstraint("sender_id", "client_id"),)

    id: int | None = Field(default = None, primary_key = True)
    conversation_id: int = Field(foreign_key = "conversation.id", index = True)
    sender_id: int = Field(foreign_key = "user.id")
    kind: str = Field(max_length = 8)
    text: str | None = None
    media_file: str | None = None
    media_mime: str | None = None
    duration_ms: int | None = None
    client_id: str = Field(max_length = 64)
    created_at: int = Field(default_factory = now_ms)
