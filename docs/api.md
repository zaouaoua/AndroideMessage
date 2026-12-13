# Contrat d'API Pigeon

Ce document est la référence commune au back-end FastAPI (`backend/`) et à l'app Android (`android/`).
Toute modification de l'API doit d'abord être reportée ici.

## Conventions

- URL de base : `http(s)://<hôte>:8000`. L'app la saisit à l'écran de connexion ; sur l'émulateur, c'est `http://10.0.2.2:8000`.
- Corps de requête et de réponse en JSON (UTF-8), sauf pour la connexion (formulaire) et l'envoi de médias (multipart).
- Authentification : en-tête `Authorization: Bearer <access_token>` sur toutes les routes, sauf `/auth/*` et `/health`.
- **Horodatages** : entiers, en millisecondes depuis l'epoch Unix (UTC). Les champs s'appellent `created_at` et `updated_at`.
- Identifiants : entiers croissants. L'ordre des `id` de messages est l'ordre chronologique.
- Erreurs : `{"detail": "<message en français>"}`. Les erreurs de validation (422) ont le format standard de FastAPI (`detail` est alors une liste).

## Objets

```jsonc
// UserPublic
{ "id": 1, "username": "alice" }

// TokenResponse
{ "access_token": "<jwt>", "token_type": "bearer", "user": UserPublic }

// MessagePublic
{
  "id": 42,
  "conversation_id": 3,
  "sender_id": 1,
  "kind": "text",            // "text" | "image" | "audio"
  "text": "Salut",           // null pour image/audio
  "media_url": null,         // chemin relatif "/media/42" pour image/audio, à préfixer par l'URL de base
  "media_mime": null,        // ex. "image/jpeg", "audio/mp4"
  "duration_ms": null,       // durée du vocal (audio uniquement, facultative)
  "client_id": "6f1c…",      // UUID généré par l'app, unique par expéditeur
  "created_at": 1765656000000
}

// ConversationPublic (toujours vue du point de vue de l'utilisateur connecté)
{
  "id": 3,
  "other_user": UserPublic,
  "last_message": MessagePublic | null,
  "updated_at": 1765656000000,  // date du dernier message, sinon date de création
  "created_at": 1765650000000
}
```

## Routes REST

| Méthode et chemin | Entrée | Réponse |
|---|---|---|
| `POST /auth/register` | JSON `{username, password}`. `username` : 3 à 32 caractères `[A-Za-z0-9_.-]` ; `password` : 6 à 128 caractères | **201** `TokenResponse` (inscription et connexion en un appel). **409** si le pseudo est déjà pris (comparaison insensible à la casse). **422** |
| `POST /auth/login` | `application/x-www-form-urlencoded` : `username`, `password` (OAuth2 password flow) | **200** `TokenResponse`. **401** si les identifiants sont incorrects |
| `GET /users/me` | – | `UserPublic` |
| `GET /users?search=<texte>` | `search` : 1 à 32 caractères | `UserPublic[]` : au plus 20 résultats, recherche par sous-chaîne insensible à la casse, triés par pseudo, sans l'utilisateur courant |
| `GET /conversations` | – | `ConversationPublic[]` triées par `updated_at` décroissant |
| `POST /conversations` | JSON `{user_id}` | **200** `ConversationPublic` : renvoie la conversation 1-à-1 existante ou la crée. **400** si `user_id` désigne l'utilisateur courant. **404** si l'utilisateur est inconnu |
| `GET /conversations/{id}` | – | `ConversationPublic`. **404** si la conversation n'existe pas ou si l'utilisateur n'y participe pas |
| `GET /conversations/{id}/messages` | Requête : `before`, `after` (id de message, facultatifs), `limit` (1 à 100, 50 par défaut) | `MessagePublic[]`, **toujours par `id` croissant**. Sans paramètre : les `limit` derniers messages. `before=X` : les `limit` messages les plus récents d'`id < X` (pour remonter l'historique). `after=X` : les `limit` premiers messages d'`id > X` (rattrapage après une reconnexion) |
| `POST /conversations/{id}/messages` | JSON `{text, client_id}`. `text` : 1 à 4000 caractères ; `client_id` : 1 à 64 caractères | **201** `MessagePublic`. **200** avec le message existant si ce `client_id` a déjà été envoyé par cet utilisateur (envoi idempotent) |
| `POST /conversations/{id}/messages/media` | `multipart/form-data` : `kind` (`image` ou `audio`), `client_id`, `duration_ms` (facultatif), `file` (le Content-Type de la partie compte) | **201** ou **200** (idempotent) `MessagePublic`. **415** si le type MIME n'est pas accepté ou ne correspond pas à `kind`. **413** au-delà de 10 Mo |
| `GET /media/{message_id}` | – | Contenu binaire avec le bon `Content-Type` ; requêtes `Range` acceptées. **404** si l'utilisateur ne participe pas à la conversation |
| `GET /health` | – (sans authentification) | `{"status": "ok"}` |

Types MIME acceptés :
- `image` : `image/jpeg`, `image/png`, `image/webp`
- `audio` : `audio/mp4`, `audio/x-m4a`, `audio/m4a`, `audio/aac`, `audio/mpeg`, `audio/ogg`

L'app Android envoie les photos en `image/jpeg` et les vocaux en `audio/mp4` (fichier `.m4a`).

Toute route `/conversations/{id}/…` renvoie **404** (et non 403) quand l'utilisateur ne participe pas à la conversation.

## WebSocket temps réel

- URL : `ws(s)://<hôte>:8000/ws?token=<access_token>`. L'en-tête `Authorization: Bearer <token>` est aussi accepté.
- Un jeton absent ou invalide fait refuser la connexion (fermeture avec le code 1008, ou HTTP 403 pendant la négociation).
- Le serveur envoie des messages JSON :

  ```json
  { "type": "message.new", "message": MessagePublic }
  ```

  Chaque nouveau message est diffusé **aux deux participants**, y compris sur les autres connexions de l'expéditeur. L'app déduplique grâce à `id` et `client_id`.
- Si l'app reçoit un `conversation_id` inconnu, elle appelle `GET /conversations/{id}`.
- Le client peut envoyer le texte `ping`, auquel le serveur répond `pong`. Les pings natifs du protocole WebSocket (`pingInterval` d'OkHttp) suffisent aussi.
- À la reconnexion, l'app rattrape les messages manqués avec `GET /conversations/{id}/messages?after=<dernier id connu>`.
- Limite : le serveur tourne avec **un seul worker** Uvicorn, car la liste des connexions est gardée en mémoire.
