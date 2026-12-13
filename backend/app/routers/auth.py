"""Inscription et connexion."""

from typing import Annotated

from fastapi import APIRouter
from fastapi import Depends
from fastapi import HTTPException
from fastapi import status
from fastapi.security import OAuth2PasswordRequestForm
from sqlalchemy import func
from sqlalchemy.exc import IntegrityError
from sqlmodel import select
from sqlmodel.ext.asyncio.session import AsyncSession

from app.db import SessionDep
from app.db import SettingsDep
from app.models import User
from app.schemas import TokenResponse
from app.schemas import UserCreate
from app.schemas import UserPublic
from app.security import create_access_token
from app.security import hash_password
from app.security import verify_password


router = APIRouter(prefix = "/auth", tags = ["authentification"])

USERNAME_TAKEN = "Ce pseudo est déjà pris"


async def find_user_by_username(
    session: AsyncSession,
    username: str,
) -> User | None:
    """Cherche un utilisateur sans tenir compte de la casse."""
    result = await session.exec(
        select(User).where(func.lower(User.username) == username.lower())
    )
    return result.first()


@router.post(
    "/register",
    status_code = status.HTTP_201_CREATED,
    response_model = TokenResponse,
)
async def register(
    data: UserCreate,
    session: SessionDep,
    settings: SettingsDep,
) -> TokenResponse:
    """Crée un compte et renvoie directement un jeton."""
    if await find_user_by_username(session, data.username) is not None:
        raise HTTPException(
            status_code = status.HTTP_409_CONFLICT,
            detail = USERNAME_TAKEN,
        )
    user = User(
        username = data.username,
        password_hash = await hash_password(data.password),
    )
    session.add(user)
    try:
        await session.commit()
    except IntegrityError:
        await session.rollback()
        raise HTTPException(
            status_code = status.HTTP_409_CONFLICT,
            detail = USERNAME_TAKEN,
        )
    return TokenResponse(
        access_token = create_access_token(user.id, settings),
        user = UserPublic.from_user(user),
    )


@router.post("/login", response_model = TokenResponse)
async def login(
    form: Annotated[OAuth2PasswordRequestForm, Depends()],
    session: SessionDep,
    settings: SettingsDep,
) -> TokenResponse:
    """Connexion par formulaire OAuth2 (pseudo et mot de passe)."""
    user = await find_user_by_username(session, form.username)
    hashed = user.password_hash if user is not None else None
    if not await verify_password(form.password, hashed):
        raise HTTPException(
            status_code = status.HTTP_401_UNAUTHORIZED,
            detail = "Pseudo ou mot de passe incorrect",
            headers = {"WWW-Authenticate": "Bearer"},
        )
    return TokenResponse(
        access_token = create_access_token(user.id, settings),
        user = UserPublic.from_user(user),
    )
