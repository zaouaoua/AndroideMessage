"""Moteur SQLAlchemy async et dépendance de session."""

from collections.abc import AsyncIterator
from typing import Annotated

from fastapi import Depends
from sqlalchemy import event
from sqlalchemy.ext.asyncio import AsyncEngine
from sqlalchemy.ext.asyncio import async_sessionmaker
from sqlalchemy.ext.asyncio import create_async_engine
from sqlmodel.ext.asyncio.session import AsyncSession
from starlette.requests import HTTPConnection

from app.config import Settings


def _set_sqlite_pragmas(dbapi_connection, connection_record) -> None:
    """Active les clés étrangères, le WAL et le délai d'attente."""
    cursor = dbapi_connection.cursor()
    cursor.execute("PRAGMA foreign_keys = ON")
    cursor.execute("PRAGMA journal_mode = WAL")
    cursor.execute("PRAGMA busy_timeout = 5000")
    cursor.close()


def create_engine(settings: Settings) -> AsyncEngine:
    """Crée le moteur async pour la base SQLite."""
    engine = create_async_engine(settings.database_url)
    event.listen(engine.sync_engine, "connect", _set_sqlite_pragmas)
    return engine


def create_sessionmaker(
    engine: AsyncEngine,
) -> async_sessionmaker[AsyncSession]:
    """Crée la fabrique de sessions async."""
    return async_sessionmaker(
        engine,
        class_ = AsyncSession,
        expire_on_commit = False,
    )


def get_settings(connection: HTTPConnection) -> Settings:
    """Renvoie la configuration de l'application."""
    return connection.app.state.settings


async def get_session(
    connection: HTTPConnection,
) -> AsyncIterator[AsyncSession]:
    """Ouvre une session de base de données pour la requête."""
    async with connection.app.state.sessionmaker() as session:
        yield session


SessionDep = Annotated[AsyncSession, Depends(get_session)]
SettingsDep = Annotated[Settings, Depends(get_settings)]
