# Pigeon – application Android

Messagerie 1-à-1 : messages texte, photos prises dans l'app (CameraX), messages vocaux,
temps réel par WebSocket et historique consultable hors ligne (Room).
Le back-end FastAPI se trouve dans `../backend/` ; le contrat d'API commun est `../docs/api.md`.

## Prérequis

- JDK 25 (toolchain du démon Gradle, voir `gradle/gradle-daemon-jvm.properties`) ; le code est compilé en Java/JVM 17.
- SDK Android avec la plateforme `android-37.0` et les build-tools 36. Le fichier `local.properties`
  (non versionné) indique le SDK : `sdk.dir=/home/user/Android/Sdk`.
- Gradle 9.6.0 via le wrapper (`./gradlew`), AGP 9.4.1 avec le Kotlin intégré à AGP 9.

## Build et tests

```bash
cd android
./gradlew :app:assembleDebug                # APK : app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:testDebugUnitTest            # tests JVM (ViewModel de connexion, déduplication, utilitaires)
./gradlew :app:assembleDebugAndroidTest     # compile le test instrumenté du DAO Room
./gradlew :app:connectedDebugAndroidTest    # exécute ce test sur un émulateur ou un appareil branché
./gradlew :app:lintDebug                    # lint Android
./gradlew installDebug                      # installe l'APK sur l'appareil connecté
```

## Architecture

MVVM avec Room comme **source de vérité** : les écrans observent des `Flow` Room, le réseau
(REST et WebSocket) ne fait qu'écrire dans Room.

```
app/src/main/java/com/nicosaif/pigeon/
  PigeonApp.kt            Application Hilt ; ImageLoader Coil branché sur le client OkHttp authentifié ;
                          AppStartup (WebSocket, déconnexion sur 401, envois interrompus → FAILED)
  MainActivity.kt         activité unique (Compose, edge-to-edge)
  data/
    SessionStore.kt       DataStore Preferences : URL du serveur, jeton, id et pseudo (+ copie en mémoire)
    Mappers.kt            DTO → entités Room
    local/                Room : ConversationEntity, MessageEntity (LocalStatus PENDING/SENT/FAILED,
                          client_id unique, local_media_path), DAO, MessageUpsert (fusion pure, testée)
    remote/               PigeonApi (Retrofit), DTO, BaseUrlInterceptor, AuthInterceptor,
                          UnauthorizedEvents, ChatSocket (WebSocket OkHttp)
    repository/           AuthRepository, ConversationRepository, MessageRepository
  di/AppModule.kt         modules Hilt : Json, OkHttp, Retrofit, Room, portée applicative
  media/                  ImageCompressor (JPEG ≤ 1600 px, qualité 80, EXIF), AudioRecorder (MediaRecorder
                          AAC/.m4a), AudioPlayer (Media3 ExoPlayer + OkHttpDataSource, un seul lecteur)
  ui/                     Navigation.kt (routes typées @Serializable), theme/, common/,
                          login/, conversations/, search/, chat/, camera/
  util/                   ServerUrl (normalisation, URL des médias), Formatters (heures, durées)
```

### Points clés

- **URL de base saisie à l'exécution** : Retrofit utilise un hôte factice (`http://pigeon.invalid/`)
  que `BaseUrlInterceptor` remplace à chaque requête par l'URL de la session (schéma, hôte, port,
  préfixe de chemin). Rien n'est figé à la compilation.
- **Authentification** : `AuthInterceptor` ajoute `Authorization: Bearer <jeton>` aux requêtes vers
  le serveur de la session (API, photos Coil, vocaux ExoPlayer, WebSocket). Un 401 (ou un refus du
  WebSocket) déclenche la déconnexion : jeton effacé, base Room et médias locaux vidés, retour à
  l'écran de connexion.
- **Flux d'envoi** : un `client_id` (UUID) est généré, le message est inséré en `PENDING` (avec
  `local_media_path` pour un média), puis l'API est appelée ; la réponse le fait passer en `SENT`
  avec les données serveur, sinon il passe en `FAILED`. « Réessayer » renvoie avec le même
  `client_id` (idempotent côté serveur). Les envois tournent dans la portée de l'application.
- **Déduplication** : chaque message serveur (REST ou WebSocket) est fusionné par id serveur, sinon
  par `client_id` (`MessageUpsert`), dans une transaction Room.
- **Temps réel** : `ChatSocket` ouvre `ws(s)://…/ws?token=…` (ping toutes les 20 s) quand l'app est
  au premier plan (`ProcessLifecycleOwner`) et l'utilisateur connecté. Reconnexion avec backoff
  exponentiel (1 s à 30 s). À chaque connexion : rafraîchissement de la liste des conversations et
  rattrapage `?after=<dernier id>` des conversations en cache. Un `message.new` pour une
  conversation inconnue déclenche `GET /conversations/{id}`.
- **Photo** : CameraX (`LifecycleCameraController` + `PreviewView`), bascule avant/arrière, écran de
  validation (Reprendre / Envoyer), compression avant l'envoi en `image/jpeg`.
- **Vocal** : appui maintenu sur le micro pour enregistrer, relâcher pour envoyer, glisser vers la
  gauche pour annuler ; enregistrements de moins de 500 ms ignorés ; envoi en `audio/mp4`
  avec `duration_ms`.

## Bibliothèques

| Bibliothèque | Version | Rôle |
|---|---|---|
| Android Gradle Plugin (Kotlin intégré) | 9.4.1 | build Android, compilation Kotlin |
| Kotlin (plugins Compose et serialization) | 2.4.21 | compilateur Compose, kotlinx.serialization |
| KSP | 2.3.15 | génération de code pour Hilt et Room |
| Compose BOM / Material 3 | 2026.09.00 | interface, thème clair/sombre, couleurs dynamiques |
| Navigation Compose | 2.10.2 | navigation avec routes typées |
| Lifecycle (viewmodel-compose, runtime-compose, process) | 2.11.1 | ViewModel, `collectAsStateWithLifecycle`, premier plan |
| Hilt / androidx.hilt | 2.61 / 1.4.0 | injection de dépendances, `hiltViewModel()` |
| Room | 2.8.5 | cache local, source de vérité |
| DataStore Preferences | 1.3.0 | session et URL du serveur |
| Retrofit + convertisseur kotlinx.serialization | 3.0.0 | API REST |
| OkHttp | 5.5.1 | HTTP, WebSocket, intercepteurs |
| kotlinx.serialization JSON | 1.13.0 | JSON (`ignoreUnknownKeys = true`) |
| CameraX (core, camera2, lifecycle, view) | 1.7.0 | photo intégrée |
| ExifInterface | 1.4.2 | orientation des photos |
| Media3 ExoPlayer + OkHttp | 1.11.1 | lecture des vocaux avec le client authentifié |
| Coil 3 (compose, network-okhttp) | 3.6.3 | affichage des photos |
| JUnit 4, kotlinx-coroutines-test, AndroidX Test | 4.13.2, 1.11.0, 1.3.0/1.7.0 | tests |

Le Compose BOM 2026.12.00 et Coil 3.7.0 exigent `compileSdk` 37.1 alors que seule la plateforme
`android-37.0` est installée : on garde donc les dernières versions compatibles 37.0. Kotlin 2.5.0 est
écarté car Hilt 2.61 ne lit pas encore ses métadonnées. Ces épinglages sont signalés à lint
dans `app/lint.xml`.

## URL du serveur

L'URL est saisie (et mémorisée) sur l'écran de connexion ; le schéma `http://` est ajouté s'il manque.

- **Émulateur** : `http://10.0.2.2:8000` (valeur par défaut ; `10.0.2.2` désigne la machine hôte).
- **Téléphone réel sur le même réseau Wi-Fi** : l'adresse IP locale de la machine qui fait tourner le
  back-end, par exemple `http://192.168.1.20:8000` (le serveur doit écouter sur `0.0.0.0` et le
  pare-feu laisser passer le port 8000).
- **Production** : une URL HTTPS, par exemple `https://pigeon.example.org` ; le WebSocket passe alors
  automatiquement en WSS. Le trafic HTTP en clair n'est autorisé (`res/xml/network_security_config.xml`)
  que pour le développement : en production, passer `cleartextTrafficPermitted` à `false`.

## Test avec deux émulateurs

1. Lancer le back-end (voir `../backend/README.md`) sur le port 8000 de la machine hôte.
2. Créer deux AVD dans Android Studio (Device Manager), ou dupliquer l'AVD existant, puis les démarrer :
   `emulator -avd Medium_Phone_API_37.0` et `emulator -avd <second AVD> -read-only` si l'on
   réutilise la même image.
3. Installer l'app sur chacun : `./gradlew installDebug` (installe sur tous les appareils connectés),
   ou `adb -s emulator-5554 install app/build/outputs/apk/debug/app-debug.apk`.
4. Sur chaque émulateur, garder l'URL `http://10.0.2.2:8000` et créer un compte (par exemple `alice`
   et `bob`).
5. Sur le premier, bouton crayon → rechercher `bob` → ouvrir la conversation, puis envoyer un texte ;
   il doit apparaître immédiatement chez l'autre (WebSocket).
6. **Photo** : la caméra arrière de l'émulateur est une scène virtuelle (`VirtualScene`) et la caméra
   avant un motif ou la webcam (réglable dans *AVD → Advanced Settings → Camera*). Bouton appareil
   photo → déclencheur → Envoyer.
7. **Vocal** : le micro de l'hôte doit être activé dans l'émulateur : *Extended controls* (…) →
   *Microphone* → cocher *Virtual microphone uses host audio input*. Maintenir le bouton micro,
   parler, relâcher. Glisser vers la gauche pendant l'enregistrement pour annuler.
8. **Hors ligne** : couper le réseau d'un émulateur (mode avion) : l'historique reste visible, un
   nouveau message passe en échec ; toucher « Réessayer » après le retour du réseau.

## Limites connues

- Pas de notifications push : les messages n'arrivent en temps réel que lorsque l'app est au
  premier plan ; ils sont rattrapés à l'ouverture suivante.
- Les vocaux en attente d'envoi sont stockés dans `cacheDir`, que le système peut vider : un renvoi
  d'un vocal ancien en échec peut alors échouer définitivement.
- Les photos et vocaux reçus sont relus depuis le serveur (cache disque de Coil pour les photos) ;
  il n'y a pas de téléchargement hors ligne des vocaux reçus.
- La base Room est en version 1 ; un changement de schéma la recrée (`fallbackToDestructiveMigration`),
  ce qui convient à un cache.
