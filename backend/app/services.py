"""Fonctions partagées par les routeurs."""

from collections.abc import Sequence

from fastapi import HTTPException
from fastapi import status
from sqlalchemy.exc import IntegrityError
from sqlmodel import col
from sqlmodel import select
from sqlmodel.ext.asyncio.session import AsyncSession

from app.models import Conversation
from app.models import Message
from app.models import User
from app.schemas import ConversationPublic
from app.schemas import MessagePublic
from app.schemas import UserPublic
from app.ws import ConnectionManager


def other_user_id(conversation: Conversation, user_id: int) -> int:
    """Renvoie l'id de l'interlocuteur de user_id."""
    if conversation.user_a_id == user_id:
        return conversation.user_b_id
    return conversation.user_a_id


def is_member(conversation: Conversation, user_id: int) -> bool:
    """Indique si l'utilisateur participe à la conversation."""
    return user_id in (conversation.user_a_id, conversation.user_b_id)


async def get_member_conversation(
    session: AsyncSession,
    conversation_id: int,
    user: User,
) -> Conversation:
    """Renvoie la conversation, ou 404 si l'utilisateur n'y est pas."""
    conversation = await session.get(Conversation, conversation_id)
    if conversation is None or not is_member(conversation, user.id):
        raise HTTPException(
            status_code = status.HTTP_404_NOT_FOUND,
            detail = "Conversation introuvable",
        )
    return conversation


async def build_conversations(
    session: AsyncSession,
    conversations: Sequence[Conversation],
    user_id: int,
) -> list[ConversationPublic]:
    """Construit les ConversationPublic en deux requêtes au plus."""
    if not conversations:
        return []
    other_ids = {other_user_id(item, user_id) for item in conversations}
    users_result = await session.exec(
        select(User).where(col(User.id).in_(other_ids))
    )
    users = {item.id: item for item in users_result}
    last_ids = {
        item.last_message_id
        for item in conversations
        if item.last_message_id is not None
    }
    messages: dict[int, Message] = {}
    if last_ids:
        messages_result = await session.exec(
            select(Message).where(col(Message.id).in_(last_ids))
        )
        messages = {item.id: item for item in messages_result}
    result = []
    for conversation in conversations:
        other = users[other_user_id(conversation, user_id)]
        last_message = messages.get(conversation.last_message_id)
        result.append(ConversationPublic(
            id = conversation.id,
            other_user = UserPublic.from_user(other),
            last_message = (
                MessagePublic.from_message(last_message)
                if last_message is not None
                else None
            ),
            updated_at = conversation.updated_at,
            created_at = conversation.created_at,
        ))
    return result


async def build_conversation(
    session: AsyncSession,
    conversation: Conversation,
    user_id: int,
) -> ConversationPublic:
    """Construit une seule ConversationPublic."""
    built = await build_conversations(session, [conversation], user_id)
    return built[0]


async def find_message_by_client_id(
    session: AsyncSession,
    sender_id: int,
    client_id: str,
) -> Message | None:
    """Renvoie le message déjà envoyé avec ce client_id, s'il existe."""
    result = await session.exec(
        select(Message).where(
            Message.sender_id == sender_id,
            Message.client_id == client_id,
        )
    )
    return result.first()


async def create_message(
    session: AsyncSession,
    manager: ConnectionManager,
    conversation: Conversation,
    message: Message,
) -> tuple[Message, bool]:
    """Enregistre et diffuse un message.

    Renvoie le message et True s'il vient d'être créé, ou le message
    existant et False si le couple (sender_id, client_id) existait.
    """
    conversation_id = conversation.id
    session.add(message)
    try:
        await session.flush()
    except IntegrityError:
        await session.rollback()
        existing = await find_message_by_client_id(
            session, message.sender_id, message.client_id,
        )
        if existing is None:
            raise
        return existing, False
    conversation = await session.get(Conversation, conversation_id)
    conversation.last_message_id = message.id
    conversation.updated_at = message.created_at
    session.add(conversation)
    await session.commit()
    payload = {
        "type": "message.new",
        "message": MessagePublic.from_message(message).model_dump(
            mode = "json",
        ),
    }
    await manager.send_to_users(
        [conversation.user_a_id, conversation.user_b_id], payload,
    )
    return message, True
