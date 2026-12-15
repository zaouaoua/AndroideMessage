# Pigeon : back-end

API de la messagerie Pigeon : FastAPI, SQLite (SQLAlchemy async avec
`aiosqlite`), JWT et WebSocket pour le temps réel.

Le contrat d'API (routes, champs JSON, codes HTTP, WebSocket) est décrit
dans [`../docs/api.md`](../docs/api.md). Une fois le serveur lancé, la
documentation interactive Swagger est disponible sur `/docs`.

## Organisation

```
app/
  main.py        fabrique create_app() et lifespan (dossiers, tables)
  config.py      Settings (variables PIGEON_*)
  db.py          moteur async, sessions, dépendances SessionDep et SettingsDep
  models.py      tables User, Conversation, Message (SQLModel)
  schemas.py     schémas d'entrée et de sortie
  security.py    argon2, JWT, utilisateur courant
  services.py    contrôle d'appartenance, création et diffusion des messages
  ws.py          ConnectionManager (WebSockets en mémoire)
  routers/       auth, users, conversations, messages, media, realtime
tests/           pytest + TestClient
```

## Développement local

uv n'a pas besoin d'être installé : on utilise l'image officielle d'uv.
Depuis le dossier `backend/` :

```sh
# Mettre à jour uv.lock après une modification de pyproject.toml
podman run --rm -v "$PWD":/app:Z -w /app \
  -v pigeon-uv-cache:/root/.cache/uv \
  ghcr.io/astral-sh/uv:python3.14-trixie-slim uv lock

# Tests et lint
podman run --rm -v "$PWD":/app:Z -w /app \
  -v pigeon-uv-cache:/root/.cache/uv -e UV_LINK_MODE=copy \
  ghcr.io/astral-sh/uv:python3.14-trixie-slim \
  sh -c "uv sync && uv run pytest -q && uv run flake8 app tests"

# Serveur de développement sur http://localhost:8000
podman run --rm -it -v "$PWD":/app:Z -w /app -p 8000:8000 \
  -v pigeon-uv-cache:/root/.cache/uv -e UV_LINK_MODE=copy \
  -e PIGEON_SECRET_KEY=une-cle-de-developpement-assez-longue \
  ghcr.io/astral-sh/uv:python3.14-trixie-slim \
  uv run uvicorn app.main:create_app --factory --reload \
    --host 0.0.0.0 --port 8000
```

Si le dossier se trouve sur un système de fichiers qui ne gère pas le
réétiquetage SELinux (virtiofs, NFS…), `:Z` provoque une erreur
« Permission denied » : remplacez-le par l'option
`--security-opt label=disable`.

Avec uv installé localement, les mêmes commandes s'écrivent
`uv sync`, `uv run pytest`, `uv run flake8 app tests`.

### Style de code

PEP 8, avec une exception maison : un espace de chaque côté de chaque `=`,
y compris pour les arguments nommés (`f(x = 1)`). flake8 est configuré en
conséquence (`.flake8`, E251 ignoré). **Ne pas utiliser black ni
`ruff format`**, qui supprimeraient ces espaces.

## Image OCI

```sh
podman build -t pigeon-api:latest .

podman run -d --name pigeon-api -p 8000:8000 \
  -v pigeon-data:/data \
  -e PIGEON_SECRET_KEY="$(openssl rand -hex 32)" \
  pigeon-api:latest
```

- Construction en deux étapes : dépendances installées par uv
  (`uv sync --frozen --no-dev`), puis exécution sur
  `python:3.14-slim-trixie`.
- Le processus tourne sous l'utilisateur non-root `pigeon` (uid 10001).
- **Volume `/data`** : base SQLite (`pigeon.db`, en mode WAL) et dossier
  `media/` (photos et vocaux). C'est le seul état à sauvegarder ;
  sans volume, tout est perdu à la suppression du conteneur.
- Port exposé : 8000. TLS (HTTPS/WSS) est assuré par l'infrastructure
  en amont (reverse proxy) ; Uvicorn est lancé avec `--proxy-headers`.

### Sonde de santé

`GET /health` répond `{"status": "ok"}` sans authentification. L'image ne
déclare pas de `HEALTHCHECK` (instruction ignorée par le format OCI) :
configurez la sonde côté infrastructure (Kubernetes, Quadlet,
`podman run --health-cmd`…), par exemple :

```sh
podman run ... --health-cmd \
  'python -c "import urllib.request; urllib.request.urlopen(\"http://127.0.0.1:8000/health\")"' \
  pigeon-api:latest
```

### Un seul worker

Les connexions WebSocket sont gardées **en mémoire** dans le processus.
Il faut donc un seul worker Uvicorn (`--workers 1`, valeur de l'image) et
une seule réplique du conteneur : avec plusieurs processus, un message
ne serait diffusé qu'aux clients connectés au même processus. SQLite va
dans le même sens.

### Publication sur ghcr.io (CI/CD)

Le workflow [`.github/workflows/backend.yml`](../.github/workflows/backend.yml)
lance les tests et flake8, construit l'image, vérifie que `GET /health`
répond, puis publie `ghcr.io/<propriétaire>/pigeon-api` (amd64 et arm64) :

| Événement | Tags publiés |
|---|---|
| Pull request touchant `backend/` | aucun (construction et test seulement) |
| Push sur `main` touchant `backend/` | `main`, `sha-<commit>` |
| Tag `backend-vX.Y.Z` | `X.Y.Z`, `X.Y`, `latest`, `sha-<commit>` |

Pour une release, mettre la version à jour dans `pyproject.toml` (le
workflow refuse un tag qui ne correspond pas), puis :

```sh
git tag backend-v1.1.0 && git push origin backend-v1.1.0
podman pull ghcr.io/<propriétaire>/pigeon-api:1.1.0
```

## Variables d'environnement

| Variable | Défaut | Rôle |
|---|---|---|
| `PIGEON_SECRET_KEY` | *(obligatoire)* | Clé de signature des JWT, 16 caractères minimum (32 ou plus recommandés) |
| `PIGEON_DATA_DIR` | `data` (`/data` dans l'image) | Dossier de la base SQLite et des médias |
| `PIGEON_TOKEN_EXPIRE_MINUTES` | `43200` (30 jours) | Durée de validité des jetons |
| `PIGEON_MAX_UPLOAD_BYTES` | `10485760` (10 Mio) | Taille maximale d'une photo ou d'un vocal |
| `PIGEON_JWT_ALGORITHM` | `HS256` | Algorithme de signature des JWT |
