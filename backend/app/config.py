"""Configuration de l'application, lue dans les variables PIGEON_*."""

from pathlib import Path

from pydantic import Field
from pydantic_settings import BaseSettings
from pydantic_settings import SettingsConfigDict


class Settings(BaseSettings):
    """Paramètres du serveur Pigeon."""

    model_config = SettingsConfigDict(env_prefix = "PIGEON_")

    secret_key: str = Field(min_length = 16)
    data_dir: Path = Path("data")
    token_expire_minutes: int = 60 * 24 * 30
    max_upload_bytes: int = 10 * 1024 * 1024
    jwt_algorithm: str = "HS256"

    @property
    def database_url(self) -> str:
        """URL SQLAlchemy de la base SQLite."""
        return f"sqlite+aiosqlite:///{self.data_dir}/pigeon.db"

    @property
    def media_dir(self) -> Path:
        """Dossier des photos et des messages vocaux."""
        return self.data_dir / "media"
