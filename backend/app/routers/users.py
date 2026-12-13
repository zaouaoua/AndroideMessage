"""Profil courant et recherche d'utilisateurs."""

from typing import Annotated

from fastapi import APIRouter
from fastapi import Query
from sqlalchemy import func
from sqlmodel import select

from app.db import SessionDep
from app.models import User
from app.schemas import UserPublic
from app.security import CurrentUser


router = APIRouter(prefix = "/users", tags = ["utilisateurs"])

SEARCH_LIMIT = 20


@router.get("/me", response_model = UserPublic)
async def read_me(user: CurrentUser) -> UserPublic:
    """Renvoie l'utilisateur connecté."""
    return UserPublic.from_user(user)


@router.get("", response_model = list[UserPublic])
async def search_users(
    user: CurrentUser,
    session: SessionDep,
    search: Annotated[str, Query(min_length = 1, max_length = 32)],
) -> list[UserPublic]:
    """Recherche par sous-chaîne du pseudo, sans tenir compte de la casse."""
    statement = (
        select(User)
        .where(
            func.lower(User.username).contains(
                search.lower(), autoescape = True,
            ),
            User.id != user.id,
        )
        .order_by(User.username)
        .limit(SEARCH_LIMIT)
    )
    result = await session.exec(statement)
    return [UserPublic.from_user(item) for item in result]
