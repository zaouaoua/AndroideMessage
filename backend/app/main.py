"""Fabrique de l'application FastAPI Pigeon."""

from collections.abc import AsyncIterator
from contextlib import asynccontextmanager

from fastapi import FastAPI
from sqlmodel import SQLModel

from app import models  # noqa: F401  (enregistre les tables)
from app.config import Settings
from app.db import create_engine
from app.db import create_sessionmaker
from app.routers import auth
from app.routers import conversations
from app.routers import media
from app.routers import messages
from app.routers import realtime
from app.routers import users
from app.ws import ConnectionManager


@asynccontextmanager
async def lifespan(app: FastAPI) -> AsyncIterator[None]:
    """Prépare le dossier de données et la base au démarrage."""
    settings: Settings = app.state.settings
    settings.media_dir.mkdir(parents = True, exist_ok = True)
    engine = create_engine(settings)
    async with engine.begin() as connection:
        await connection.run_sync(SQLModel.metadata.create_all)
    app.state.engine = engine
    app.state.sessionmaker = create_sessionmaker(engine)
    try:
        yield
    finally:
        await engine.dispose()


def create_app(settings: Settings | None = None) -> FastAPI:
    """Crée l'application ; lit la configuration si elle n'est pas fournie."""
    if settings is None:
        settings = Settings()
    app = FastAPI(
        title = "Pigeon API",
        description = "Messagerie 1-à-1 : texte, photos et vocaux.",
        version = "1.0.0",
        lifespan = lifespan,
    )
    app.state.settings = settings
    app.state.manager = ConnectionManager()
    app.include_router(auth.router)
    app.include_router(users.router)
    app.include_router(conversations.router)
    app.include_router(messages.router)
    app.include_router(media.router)
    app.include_router(realtime.router)

    @app.get("/health", tags = ["santé"])
    async def health() -> dict[str, str]:
        """Sonde de disponibilité, sans authentification."""
        return {"status": "ok"}

    return app
