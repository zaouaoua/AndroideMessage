# Pigeon : messagerie Android

Projet de cours : une messagerie 1-à-1 pour Android qui envoie :

- des **messages texte** ;
- des **photos prises directement dans l'application** (CameraX) ;
- des **messages vocaux** (appui maintenu sur le micro).

Les messages arrivent en temps réel par WebSocket, et l'historique reste consultable hors ligne grâce à un cache local.

## Organisation du dépôt

| Dossier | Contenu |
|---|---|
| [`backend/`](backend/) | API web **FastAPI** (Python), base **SQLite**, livrée sous forme d'**image OCI**. Voir [backend/README.md](backend/README.md) |
| [`android/`](android/) | Application **Kotlin + Jetpack Compose**. Voir [android/README.md](android/README.md) |
| [`docs/api.md`](docs/api.md) | Contrat d'API (REST + WebSocket) partagé par les deux parties |

## Choix techniques

### Back-end

| Besoin | Technologie | Pourquoi |
|---|---|---|
| Framework web | FastAPI + Uvicorn | Asynchrone, WebSocket natif, documentation OpenAPI générée (`/docs`) |
| Base de données | SQLite via SQLModel (SQLAlchemy async + aiosqlite) | Un simple fichier, aucune installation, suffisant pour le projet |
| Authentification | Pseudo + mot de passe haché (argon2, pwdlib), jeton JWT (PyJWT) | Standard, sans service externe |
| Temps réel | WebSocket FastAPI, gestionnaire de connexions en mémoire | Réception instantanée tant que l'app est ouverte |
| Médias | Fichiers sur disque (`/data/media`), servis après contrôle d'accès | Simple, sans stockage objet à gérer |
| Dépendances | uv (`pyproject.toml` + `uv.lock`) | Builds reproductibles |
| Livraison | Image OCI multi-stage, utilisateur non-root, volume `/data` | Déploiement sur l'infrastructure sur site |

### Android

| Besoin | Technologie |
|---|---|
| Langage et UI | Kotlin, Jetpack Compose, Material 3, Navigation Compose |
| Architecture | MVVM (ViewModel + StateFlow), repositories, injection avec Hilt |
| Réseau | Retrofit + OkHttp (REST), WebSocket OkHttp |
| Cache local | Room (source de vérité de l'UI), DataStore (session, URL du serveur) |
| Photo | CameraX (aperçu dans l'app, capture, compression JPEG) |
| Vocal | MediaRecorder (AAC/.m4a) pour l'enregistrement, Media3 ExoPlayer pour la lecture |
| Images | Coil 3 |

## Démarrage rapide

1. Construire et lancer le back-end :

   ```sh
   podman build -t pigeon-api backend/
   podman run -d -p 8000:8000 -v pigeon-data:/data \
     -e PIGEON_SECRET_KEY="$(openssl rand -hex 32)" pigeon-api
   ```

   La documentation interactive de l'API est alors sur http://localhost:8000/docs.

2. Ouvrir `android/` dans Android Studio (ou `cd android && ./gradlew :app:installDebug`), lancer l'app et saisir l'URL du serveur à l'écran de connexion (`http://10.0.2.2:8000` depuis l'émulateur).

Les détails (tests, variables d'environnement, test avec deux émulateurs) sont dans les README de chaque dossier.
