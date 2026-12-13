"""Hachage des mots de passe, jetons JWT et utilisateur courant."""

import functools
import time
from typing import Annotated

import jwt
from fastapi import Depends
from fastapi import HTTPException
from fastapi import status
from fastapi.security import OAuth2PasswordBearer
from pwdlib import PasswordHash
from sqlmodel.ext.asyncio.session import AsyncSession
from starlette.concurrency import run_in_threadpool

from app.config import Settings
from app.db import SessionDep
from app.db import SettingsDep
from app.models import User


password_hash = PasswordHash.recommended()
oauth2_scheme = OAuth2PasswordBearer(tokenUrl = "auth/login")


@functools.cache
def _dummy_hash() -> str:
    """Hash factice, pour vérifier en temps constant un pseudo inconnu."""
    return password_hash.hash("pigeon-mot-de-passe-factice")


async def hash_password(password: str) -> str:
    """Hache un mot de passe hors de la boucle d'événements."""
    return await run_in_threadpool(password_hash.hash, password)


async def verify_password(password: str, hashed: str | None) -> bool:
    """Vérifie un mot de passe ; un hash absent échoue en temps constant."""
    if hashed is None:
        await run_in_threadpool(
            password_hash.verify, password, _dummy_hash(),
        )
        return False
    return await run_in_threadpool(password_hash.verify, password, hashed)


def create_access_token(user_id: int, settings: Settings) -> str:
    """Crée un jeton JWT signé pour l'utilisateur."""
    expire = int(time.time()) + settings.token_expire_minutes * 60
    payload = {"sub": str(user_id), "exp": expire}
    return jwt.encode(
        payload,
        settings.secret_key,
        algorithm = settings.jwt_algorithm,
    )


async def get_user_from_token(
    session: AsyncSession,
    token: str,
    settings: Settings,
) -> User | None:
    """Renvoie l'utilisateur du jeton, ou None si le jeton est invalide."""
    try:
        payload = jwt.decode(
            token,
            settings.secret_key,
            algorithms = [settings.jwt_algorithm],
            options = {"require": ["sub", "exp"]},
        )
        user_id = int(payload["sub"])
    except (jwt.InvalidTokenError, ValueError, TypeError):
        return None
    return await session.get(User, user_id)


def credentials_exception() -> HTTPException:
    """Erreur 401 standard pour un jeton absent ou invalide."""
    return HTTPException(
        status_code = status.HTTP_401_UNAUTHORIZED,
        detail = "Jeton d'authentification invalide ou expiré",
        headers = {"WWW-Authenticate": "Bearer"},
    )


async def get_current_user(
    session: SessionDep,
    settings: SettingsDep,
    token: Annotated[str, Depends(oauth2_scheme)],
) -> User:
    """Dépendance : utilisateur authentifié par le jeton Bearer."""
    user = await get_user_from_token(session, token, settings)
    if user is None:
        raise credentials_exception()
    return user


CurrentUser = Annotated[User, Depends(get_current_user)]
