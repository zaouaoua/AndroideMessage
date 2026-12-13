"""Liste, ouverture et lecture des conversations."""

from fastapi import APIRouter
from fastapi import HTTPException
from fastapi import status
from sqlalchemy.exc import IntegrityError
from sqlmodel import col
from sqlmodel import or_
from sqlmodel import select
from sqlmodel.ext.asyncio.session import AsyncSession

from app.db import SessionDep
from app.models import Conversation
from app.models import User
from app.schemas import ConversationCreate
from app.schemas import ConversationPublic
from app.security import CurrentUser
from app.services import build_conversation
from app.services import build_conversations
from app.services import get_member_conversation


router = APIRouter(prefix = "/conversations", tags = ["conversations"])


async def find_conversation(
    session: AsyncSession,
    user_a_id: int,
    user_b_id: int,
) -> Conversation | None:
    """Cherche la conversation d'une paire triée (a < b)."""
    result = await session.exec(
        select(Conversation).where(
            Conversation.user_a_id == user_a_id,
            Conversation.user_b_id == user_b_id,
        )
    )
    return result.first()


@router.get("", response_model = list[ConversationPublic])
async def list_conversations(
    user: CurrentUser,
    session: SessionDep,
) -> list[ConversationPublic]:
    """Conversations de l'utilisateur, la plus récente d'abord."""
    result = await session.exec(
        select(Conversation)
        .where(or_(
            Conversation.user_a_id == user.id,
            Conversation.user_b_id == user.id,
        ))
        .order_by(
            col(Conversation.updated_at).desc(),
            col(Conversation.id).desc(),
        )
    )
    return await build_conversations(session, result.all(), user.id)


@router.post("", response_model = ConversationPublic)
async def open_conversation(
    data: ConversationCreate,
    user: CurrentUser,
    session: SessionDep,
) -> ConversationPublic:
    """Renvoie la conversation avec user_id, en la créant au besoin."""
    current_id = user.id
    if data.user_id == current_id:
        raise HTTPException(
            status_code = status.HTTP_400_BAD_REQUEST,
            detail = "Impossible d'ouvrir une conversation avec soi-même",
        )
    if await session.get(User, data.user_id) is None:
        raise HTTPException(
            status_code = status.HTTP_404_NOT_FOUND,
            detail = "Utilisateur introuvable",
        )
    user_a_id, user_b_id = sorted((current_id, data.user_id))
    conversation = await find_conversation(session, user_a_id, user_b_id)
    if conversation is None:
        conversation = Conversation(
            user_a_id = user_a_id,
            user_b_id = user_b_id,
        )
        session.add(conversation)
        try:
            await session.commit()
        except IntegrityError:
            await session.rollback()
            conversation = await find_conversation(
                session, user_a_id, user_b_id,
            )
    return await build_conversation(session, conversation, current_id)


@router.get("/{conversation_id}", response_model = ConversationPublic)
async def read_conversation(
    conversation_id: int,
    user: CurrentUser,
    session: SessionDep,
) -> ConversationPublic:
    """Renvoie une conversation dont l'utilisateur est participant."""
    conversation = await get_member_conversation(
        session, conversation_id, user,
    )
    return await build_conversation(session, conversation, user.id)
