# OpenTune: Project Guide

This file is the source of truth for how OpenTune is built. Read it before writing or changing code. If a change would go against it, stop and ask the maintainer first. Update this file in the same change when an approved decision changes it.

---

## 1. Project identity

- **Name:** OpenTune, an open-source Android music **streaming** app built for the long term. Melofy is streaming-only: no local music files, no MediaStore scanning, and no local audio permissions (decided 2026-12-08).
- **Platform:** Android first. Kotlin only (no new Java sources).
- **UI:** Jetpack Compose with Material 3. No XML layouts, apart from the manifest, resources and themes the platform needs.
- **Package / applicationId:** `com.opentune.app`
- **Display name:** users see the app as **Melofy** (`app_name` in `res/values/strings.xml`). The project, package, classes, themes and Gradle identifiers stay **OpenTune**. Don't rename them without approval. Text users see must use `@string/app_name`, never a hard-coded name.
- **Repository:** GitHub `biswassuman2023-ctrl/Melofy` (`origin`)
- **Default branch:** `master` (intended). The GitHub remote currently has no `master`: its default is `feature/foundation`. Changing that is deferred until the maintainer decides.

### Principles
1. **Provider policy (revised 2026-12-08, see §8.6).** Every provider needs the maintainer's explicit approval and is isolated, can be switched off on its own, and can be removed. The maintainer accepted YouTube through InnerTubeX, which uses YouTube's undocumented InnerTube API, as Melofy's **primary** provider, for a personal, non-commercial project. That exception covers only what InnerTubeX does through its own public API. *(Revised 2026-12-08 for Phase 3D:)* this explicitly includes `InnerTubeExtractor`, whose stream resolution runs YouTube's player code in the library's QuackJS backend to decode stream URLs ("player cipher deobfuscation"). The maintainer accepts the legal and terms-of-service risk of that. It is used only as a black box: Melofy never writes, copies, patches or tunes cipher, signature or `n`-parameter code, supplies no `TokenProvider` (so PO-token clients are skipped), never uses the authenticated or TV-credential extraction paths, and never signs in to a Google account. Melofy never implements PO-token generation (`PoTokenWebView` or similar), anti-bot or attestation circumvention, DRM circumvention, ad blocking, Premium circumvention, or any other access-control bypass. Other providers are integrated only through their official APIs.
2. **Maintainability over speed.** Small, well-named units with clear boundaries.
3. **Resilient state.** The queue, playback position, favourites and settings survive process death. Without a network, the app keeps its state and reports clearly that it can't stream.
4. **Honest compatibility.** Never claim a song or provider works based only on mocked tests. Real playback results are measured on a device or emulator and reported separately.

---

## 2. Architecture

Clean Architecture with MVVM and the repository pattern.

```
UI (Compose screens)  →  ViewModel  →  Use cases (optional)  →  Repository interfaces (domain)
                                                                  ↑ implemented by
                                              Repository impls (data) → Room / Network / Providers
```

### Layer rules
| Layer | Contains | May depend on | Must NOT depend on |
|---|---|---|---|
| `domain` | Models, repository interfaces, use cases, provider contracts | Kotlin stdlib, coroutines | Android framework, Room, Ktor, Media3, Compose |
| `data` | Repository impls, Room DB/DAO/entities, network clients, DTOs, mappers | `domain` | `ui` |
| `provider` | Provider implementations, registry, resolver | `domain`, `data` infrastructure (network, db) | `ui` |
| `playback` | MediaSessionService, player wiring, queue persistence | `domain`, `data`, `provider` (`PlaybackResolver` only) | `ui` (except the session activity intent) |
| `ui` | Compose screens, ViewModels, navigation, theme | `domain` (interfaces/models), `playback` controller API | `data` impls, DAOs, DTOs |

- ViewModels expose one immutable `StateFlow<XUiState>` per screen and receive user intents through plain functions (`onQueryChanged(...)`). One-off events (snackbars, navigation) are modelled as state or a `Channel`-backed `Flow`. Never as `LiveData`.
- Composables are stateless where possible. The screen-level composable collects state with `collectAsStateWithLifecycle()` and passes plain values and lambdas down.
- DTOs and Room entities never leave the `data` layer. Map them to domain models with explicit mapper functions.
- Use cases are added **only** when logic is shared or non-trivial. Don't write pass-through use cases.
- Errors cross layer boundaries as `AppResult<T>` (`core/common/result`), never as raw exceptions into the UI. Wrap throwing calls with `appResultOf { }`, and network calls with `safeApiCall { }` (§5). Both always rethrow `CancellationException`. Add a new `AppError` case only when the UI must handle it differently.

### Modularization strategy
- **Now:** a single `:app` module with strict package layering (§2.1). The package boundaries match the future module boundaries exactly.
- **Later (once the MVP is stable):** extract Gradle modules along those same boundaries, with `build-logic` convention plugins:
  `:core:model`, `:core:common`, `:core:database`, `:core:network`, `:core:data`, `:core:designsystem`, `:core:playback`, `:provider:api`, `:provider:<name>`, `:feature:<name>`.
- Never add a cross-package import that would create a cycle between these future modules.

### 2.1 Package structure (`com.opentune.app`)
```
com.opentune.app
├── OpenTuneApplication.kt          // @HiltAndroidApp
├── MainActivity.kt                 // single activity, sets content to ui/OpenTuneApp
├── core/
│   ├── common/
│   │   ├── dispatcher/             // @IoDispatcher, @DefaultDispatcher, @ApplicationScope qualifiers
│   │   └── result/                 // AppResult, AppError, appResultOf { }
│   └── di/                         // CoroutinesModule (dispatchers + application scope), TimeModule (Clock)
├── domain/
│   ├── model/                      // ✅ ProviderRef/ProviderId, Song/SongId, Artist, Album, Playlist, Artwork,
│   │                               //    SearchType/SearchResults, CatalogSearch/CatalogStatus, ProviderInfo/Health/Setting
│   ├── repository/                 // ✅ CatalogRepository, SongIdentityRepository, SearchHistoryRepository,
│   │                               //    ProviderSettingsRepository (later: LibraryRepository, ...)
│   └── usecase/                    // only non-trivial/shared logic (none yet)
├── data/
│   ├── local/
│   │   ├── db/                     // ✅ OpenTuneDatabase, OpenTuneMigrations
│   │   ├── dao/                    // ✅ SongIdentityDao, SearchHistoryDao
│   │   └── entity/                 // ✅ SongIdentityEntity, SearchHistoryEntity
│   ├── remote/                     // ✅ createHttpClient, networkJson, NetworkTimeouts, safeApiCall
│   ├── preferences/                // ✅ DataStoreProviderSettingsRepository
│   ├── mapper/                     // (none yet)
│   ├── repository/                 // ✅ DefaultCatalogRepository, RoomSongIdentityRepository, RoomSearchHistoryRepository
│   └── di/                         // ✅ DatabaseModule, DataStoreModule, NetworkModule, RepositoryModule
├── provider/
│   ├── api/                        // ✅ CatalogProvider, SearchSuggestionsCapability, CatalogSearchPage, CatalogSong
│   │                               //    (later: PlaybackProvider, LyricsProvider)
│   ├── registry/                   // ✅ ProviderRegistry
│   ├── resolver/                   // ✅ PlaybackResolver, StreamCache (3A); matching/ (TrackMatcher, scoring) in 3E
│   ├── youtube/                    // Phase 3D: InnerTubeX adapter. ✅ 3D.3 catalogue: YouTubeCatalogProvider, YouTubeSearchMapper,
│   │                               //    createYouTubeHttpClient, youTubeApiCall, YouTubeProvider (id). ✅ 3D.4 playback: YouTubePlaybackProvider,
│   │                               //    YouTubeStreamExtractor (InnerTubeStreamExtractor), checkYouTubeHealth. ✅ 3D.6: YouTubeModule
│   │                               //    (registration, @YouTubeHttpClient). InnerTubeX types stay here
│   ├── audius/ jamendo/ internetarchive/   // Phase 3E: official-API adapters, each pending approval (§8.6)
│   └── di/                         // ✅ ProviderModule (@Multibinds Set<CatalogProvider> and Set<PlaybackProvider>)
├── playback/                       // Phase 3 (3B done: source/, player/, di/; 3C done: session/, service/)
│   ├── source/                     // ✅ SongUri, SongStreamDataSource (+ Factory), StreamLoadErrorPolicy, stream exceptions
│   ├── player/                     // ✅ PlayerFactory (ExoPlayer + audio attributes + network wake mode), Song.toMediaItem()
│   ├── session/                    // ✅ OpenTuneSessionCallback, ControllerAccessPolicy (later: QueueItem ↔ MediaItem mapping)
│   ├── service/                    // ✅ OpenTunePlaybackService : MediaSessionService, PlaybackServiceEvents
│   ├── controller/                 // PlaybackController: UI-facing API over MediaController
│   ├── state/                      // snapshot save/restore (queue, position, repeat, shuffle)
│   └── di/                         // ✅ PlaybackModule (@StreamUpstream DefaultHttpDataSource.Factory, @ForegroundServiceTimeout)
└── ui/
    ├── OpenTuneApp.kt              // root composable: Scaffold + bottom bar + NavHost
    ├── theme/                      // existing Color/Theme/Type
    ├── navigation/                 // Routes.kt (@Serializable), TopLevelDestination, OpenTuneNavHost, OpenTuneBottomBar
    ├── components/                 // shared composables: PlaceholderContent, later TrackRow, Artwork, ...
    └── feature/
        ├── home/                   // HomeScreen + HomeViewModel + HomeUiState
        ├── search/
        ├── artist/
        ├── library/                // favourites + saved streaming items
        ├── player/                 // MiniPlayer
        └── nowplaying/             // NowPlayingScreen + queue sheet
```
Each feature package normally holds `XScreen.kt`, `XViewModel.kt` and `XUiState.kt`, with sub-composables split into separate files as they grow. ✅ marks packages that have code (end of Phase 2); the rest are planned.

---

## 3. Playback

*Status: 3B (engine), 3C (background service, session, notification) and 3D (YouTube provider, §8.7) implemented. Engine and service tests use synthetic providers and generated audio; real YouTube songs were played through the production player only in the hand-run 3D.7 measurement on the emulator (§8.7). The controller and persistence (3F, 3G) are not implemented yet, so nothing in the running app starts playback yet.*

### 3.1 Engine (implemented in Phase 3B, `playback/source`, `playback/player`)
- **`SongUri`** (pure Kotlin): `opentune://song/<songId>?ref=<providerId>/<externalId>&ref=...`. Ids are percent-encoded and ref order is kept. `parse` returns null for anything malformed. `Song.toMediaItem()` sets `mediaId` to the `SongId`, uses this URI, and adds display metadata. It never holds a stream URL.
- **`SongStreamDataSource`** is a custom `DataSource`, used as `DefaultMediaSourceFactory`'s data source factory.
  - `open` parses the `SongUri` and calls `PlaybackResolver.resolve(refs, AudioQuality.HIGH)` with `runBlocking` on the player's loading thread. It then opens the upstream with the player's `DataSpec` through `buildUpon()`, which keeps position, length, flags and key. The provider's headers are added and win on clashes.
  - The upstream is `@StreamUpstream DataSource.Factory`, provided by `PlaybackModule` as Media3's `DefaultHttpDataSource` (connect 10 s, read 15 s). No extra HTTP library is used, and Ktor doesn't carry audio bytes.
  - **Refresh:** when the upstream answers HTTP 403, 404 or 410, the resolved ref's cached stream is dropped. The song is then resolved and opened **once** more, possibly from another source. If that also fails, the **original** exception is thrown, with the second one attached as suppressed. There is never more than one refresh per `open`, and other statuses are not refreshed.
  - **Cancellation:** ExoPlayer interrupts the loading thread to cancel a load. `runBlocking` then cancels the resolver coroutine and the provider call, and `open` throws `InterruptedIOException`. A cancellation is never turned into `StreamUnavailableException` and doesn't change provider health.
  - `getUri()` returns the song URI while open, not the stream URL, so signed URLs stay out of player events and logs. It returns null after `close()`.
  - `getResponseHeaders()` delegates to the open upstream and is empty otherwise. `read` delegates too. `close()` always closes the upstream, and transfer listeners are forwarded to it.
  - **Failures:** `StreamUnavailableException(failure: PlaybackFailure)` when nothing resolves, and `InvalidSongUriException` for a non-song URI. `PlaybackException.playbackFailure()` finds the `PlaybackFailure` in a player error's cause chain.
- **`StreamLoadErrorPolicy`** extends `DefaultLoadErrorHandlingPolicy`. The player doesn't retry `StreamUnavailableException`, `InvalidSongUriException`, or HTTP 403/404/410 (already refreshed once). Everything else, such as timeouts and connection errors, gets Media3's default retries, and a retried `open` reuses the cached stream.
- **`PlayerFactory.create()`** builds an `ExoPlayer` with `USAGE_MEDIA` / `AUDIO_CONTENT_TYPE_MUSIC`, `handleAudioFocus = true`, `setHandleAudioBecomingNoisy(true)`, and the factory and policy above. The caller releases the player.
- **Wake mode (3C):** `setWakeMode(C.WAKE_MODE_NETWORK)`, with the `WAKE_LOCK` permission, keeps the CPU and Wi-Fi awake while playing.
- **Limits:**
  - Quality is fixed at `AudioQuality.HIGH`.
  - Only single-file (progressive) streams are supported.
  - `StreamInfo.mimeType` and `expiresAt` aren't passed to the player; the extractor sniffs the format.
  - Two concurrent opens of one song may resolve twice.

### 3.2 Background service and session (implemented in Phase 3C, `playback/service`, `playback/session`)
- **`OpenTunePlaybackService`** (`@AndroidEntryPoint`, extends Media3's `MediaSessionService`) owns one `ExoPlayer` from `PlayerFactory` and one `MediaSession`. `onGetSession` returns it for every controller. `onDestroy` releases the player and session and clears the listener.
  - Media3's default `onTaskRemoved` is kept: swiping the app away stops the service unless something is playing.
  - **Warm-up (3D.6):** `onCreate` calls `PlaybackResolver.warmUp()` once, in a service-owned scope on the `@DefaultDispatcher` that is cancelled in `onDestroy`. Only the ids of the providers that warmed up are logged (`OpenTunePlayback`, debug level).
  - Notification: `DefaultMediaNotificationProvider` with Melofy's own small icon (`ic_notification`) and channel name (`playback_notification_channel_name`, "Playback"). The session activity opens `MainActivity`.
  - **Foreground timeout:** after a pause Media3 keeps the service in the foreground for `@ForegroundServiceTimeout` ms. Production uses Media3's default (`DEFAULT_FOREGROUND_SERVICE_TIMEOUT_MS`, 10 minutes). Tests replace it with 3 s.
  - **`PlaybackServiceEvents`** (singleton) counts foreground starts that Android refused (`MediaSessionService.Listener.onForegroundServiceStartNotAllowedException`, API 31+). The failure is also logged with the tag `OpenTunePlayback`.
- **Controller access (`ControllerAccessPolicy`, `OpenTuneSessionCallback`):**
  - `FULL` (all default player commands, including adding and replacing items) only for a controller that is not the platform/legacy controller, not the media-notification controller, and has Melofy's own uid **and** a package name that Media3 verified as Melofy's. `isTrusted` is never used.
  - Everyone else, including the notification, Bluetooth, lock screen, system UI and other apps, gets `TRANSPORT_ONLY`: play/pause, prepare, stop, seek within the item, next/previous and reading the current item, metadata and timeline. Custom session commands: none.
  - `onAddMediaItems` refuses (`SecurityException`) unless the controller has `FULL`, and refuses (`UnsupportedOperationException`) any item whose URI isn't a `SongUri` with the same song id as its `mediaId`. So no controller can make the service play an arbitrary URL.
- **Android 17 background-audio hardening (findings on the API 37 emulator, build CE2A.260420.051.A2):**
  - The working adb command is `cmd audio set-hardening <enable|throw|disable>` / `cmd audio clear-hardening`. The documented `set-enable-hardening` is accepted silently but does nothing.
  - On API 37 `dumpsys audio` prints no `AudioHardening` lines (API 36 does print audit lines).
  - A deliberate violation (background `AudioTrack` with no foreground service) from an **instrumented** process was neither muted nor rejected, in any mode. Instrumentation exempts the app, so automated API 37 runs prove functionality only, not compliance. A non-instrumented check needs a real provider (3D) or an approved debug harness.
  - 3D.7: real YouTube streams played normally under `throw` too (still instrumented, so still exempt). On API 37 `logcat` shows AudioFlinger lines `AfPlaybackCommon: creating track with enforcement level 2 reason NONE shouldHarden 1` for each track. A non-instrumented check is still open: with YouTube registered, nothing in the app can start playback without instrumentation until the controller (3F) or UI (Phase 4) exists.
- **Not in 3C:** the `PlaybackController` (3F), queue persistence and playback resumption (3G).

- **Engine:** AndroidX Media3 `ExoPlayer`, streaming only.
- **Background playback:** `OpenTunePlaybackService : MediaSessionService`. The service owns the single `ExoPlayer` and `MediaSession`. Media3 handles the media notification and foreground-service state (`DefaultMediaNotificationProvider`).
  - Manifest (each change is approved per milestone): `INTERNET` (3B), `WAKE_LOCK`, `FOREGROUND_SERVICE` and `FOREGROUND_SERVICE_MEDIA_PLAYBACK` (3C, added), and the service declared with `foregroundServiceType="mediaPlayback"`, `exported="true"` (lint's `ExportedService` warning suppressed with a comment, because access is checked in the session callback) and the `androidx.media3.session.MediaSessionService` intent filter. `POST_NOTIFICATIONS` is not requested: on the API 37 emulator the media notification appeared without it. Never `READ_MEDIA_AUDIO` or `READ_EXTERNAL_STORAGE`.
  - Upgrading to `MediaLibraryService` (for Android Auto and other browsing clients) is a later, separate decision.
- **UI ↔ player:** the UI never touches `ExoPlayer` directly. `PlaybackController` wraps a `MediaController` connected through a `SessionToken`, and it exposes:
  - `StateFlow<PlayerUiState>` (current item, isPlaying, position, duration, repeat/shuffle, queue)
  - commands: `play(songs, startIndex)`, `playNext`, `addToQueue`, `move`, `remove`, `seekTo`, `skip*`, `toggleShuffle`, `cycleRepeat`.
- **Live queue:** ExoPlayer's playlist is the live queue (order, shuffle, repeat), so notification and Bluetooth controls behave correctly with no duplicate queue logic. Each `MediaItem.mediaId` is the Melofy `SongId`.
- **Late stream resolution:** queue items store the `SongId`, its `ProviderRef`s and display metadata (title, artists, album, duration, artwork URL), **never a stream URL**. `SongStreamDataSource` (§3.1) asks `PlaybackResolver` for the stream only when ExoPlayer opens the item, so expiring URLs aren't a problem. Phase 3 supports single-file (progressive) streams; HLS or segmented formats need a separate decision.
- **Persistent queue and state:** a copy of the queue items, the current index, position, shuffle and repeat mode is stored in Room (`queue_item` and `playback_state`, schema version 2). They are saved on change (position saves are debounced and also written on pause and stop) and restored when the service starts, so restoring doesn't depend on the UI. Playback resumption uses `MediaSession.Callback.onPlaybackResumption`.
- **Error recovery:** when an item fails, the resolver drops its cached stream and resolves once more, including fallback (§8.5). If that fails too, the item is skipped and the failure reported. Playback stops after 3 consecutive failed items so a broken queue doesn't loop.
- **Audio focus and noisy-audio** handling are done through ExoPlayer (`setAudioAttributes(..., handleAudioFocus = true)` and `setHandleAudioBecomingNoisy(true)`).

---

## 4. Data

- **Room** is used for local persistence: library, favourites, playlists, queue, playback state, cached catalogue metadata and the provider configuration.
  - DAOs return `Flow<T>` for observable reads and `suspend` functions for one-shot reads and writes.
  - `exportSchema = true`, with schemas committed under `app/schemas/`. Every schema change ships with a `Migration` and a migration test. **Never** use `fallbackToDestructiveMigration` in release builds.
- **DataStore (Preferences)** is used for small settings (theme, enabled providers, audio quality). Don't use `SharedPreferences`.
- **Coroutines and Flow** everywhere:
  - Dispatchers are injected (`@IoDispatcher` and similar). Don't hard-code `Dispatchers.IO` in classes.
  - No `GlobalScope`. Long-lived work uses an injected `@ApplicationScope CoroutineScope`.
  - ViewModels use `viewModelScope` and `stateIn(WhileSubscribed(5_000))`.
- Time is read from an injected `java.time.Clock` (`core/di/TimeModule`, UTC), never `System.currentTimeMillis()`, so tests can control it.

### 4.1 Song identity (implemented in Phase 2)
- Every song in Melofy has a **`SongId`**: a random UUID that Melofy generates. It is **never** derived from a provider's id, so it stays the same whatever provider order or availability.
- Providers return songs without Melofy ids (`CatalogSong` with one `ProviderRef`). The catalogue repository asks `SongIdentityRepository.songIdsFor(refs)`, which looks up each `(providerId, externalId)` pair and creates a new UUID only for pairs it hasn't seen. The lookup and the inserts run in one Room transaction.
- One `SongId` may have many `ProviderRef`s (the table allows it). **Cross-provider matching and automatic de-duplication are not implemented yet.** Each new pair currently gets its own `SongId`.

### 4.2 Room database (implemented in Phase 2)
- `OpenTuneDatabase` (`opentune.db`), **version 1**, `exportSchema = true`. The Room Gradle plugin writes schemas to `app/schemas/com.opentune.app.data.local.db.OpenTuneDatabase/<version>.json`. These files are committed.
- Tables:
  | Table | Columns | Keys and indexes | Purpose |
  |---|---|---|---|
  | `song_identity` | `song_id`, `provider_id`, `external_id` | PK (`provider_id`, `external_id`), so each provider id maps to one song. Index on `song_id` | Stable Melofy id ↔ provider ids |
  | `search_history` | `normalized_query`, `query`, `searched_at` | PK `normalized_query` (trimmed, lower-case). Index on `searched_at` | Recent searches. Re-searching moves an entry to the top. Kept to the newest 20 |
- Migrations: `OpenTuneMigrations.ALL` (empty at version 1) is passed to `addMigrations(...)` in `DatabaseModule`. A schema change means: bump `version`, add a `Migration` to `ALL`, commit the new schema JSON, and add a case to `OpenTuneDatabaseMigrationTest` (`MigrationTestHelper`). No destructive fallback is configured.

### 4.3 DataStore (implemented in Phase 2)
- One Preferences DataStore file, `provider_settings`, qualified `@ProviderSettingsDataStore` and running on the application scope plus the IO dispatcher.
- Per provider, two keys: `provider.<id>.enabled` (Boolean) and `provider.<id>.priority` (Int). Keys that don't match this pattern, or that have an invalid provider id, are ignored.
- A provider with no saved values uses `ProviderSetting(enabled = true, priority = 100)`. A lower priority means asked and shown first; ties are ordered by id.
- Phase 3A added a second file, `playback_provider_settings`, with the same keys, for playback providers only (§8.4).

---

## 5. Networking

- **Choice: Ktor Client** (OkHttp engine) + **kotlinx.serialization**. *(Approved 2026-12-08.)*
  - Reasons: each provider talks to a different API with its own base URL and auth, which per-provider Ktor clients and plugins handle cleanly. Ktor is coroutine-native, uses no reflection, and keeps the domain and network code ready for Kotlin Multiplatform. The OkHttp engine shares its connection pool and cache with Coil and Media3 (`OkHttpDataSource`).
  - Retrofit is not used. Do not mix HTTP client libraries.
- **No API keys in source control.** Keys come from `local.properties` or environment variables and are exposed through `BuildConfig` fields. Every provider must work, or degrade cleanly, when its key is missing.

### 5.1 Shared client (implemented in Phase 2, `data/remote`)
- `createHttpClient(engine, json, timeouts)` builds the one shared `HttpClient`. `NetworkModule` provides it as a singleton with the **OkHttp** engine. Tests pass Ktor's `MockEngine` instead.
  - `ContentNegotiation` with kotlinx.serialization JSON.
  - `HttpTimeout`: request 15 s, connect 10 s, socket 15 s (`NetworkTimeouts`).
  - `expectSuccess = true`, so non-2xx responses throw and `safeApiCall` maps them.
  - No base URL, auth, User-Agent or logging plugin. Each provider sets its own URL and auth per request.
- `networkJson()`: `ignoreUnknownKeys = true` and `explicitNulls = false`, provided as a singleton `Json`.
- `safeApiCall { }` turns every network outcome into an `AppResult`:
  | Outcome | `AppError` |
  |---|---|
  | HTTP 404, 410 | `NotFound` |
  | HTTP 408, 429, 5xx; `IOException` including Ktor request, connect and socket timeouts | `Network` |
  | Any other HTTP status | `Unexpected("HTTP <code>")` |
  | Malformed JSON or a missing field, anything else | `Unexpected(message)` |
  | `CancellationException` | rethrown, never wrapped |
- Nothing injects the shared client yet: YouTube uses its own client (§8.7). `INTERNET` was added in 3B. Provider DTOs stay inside that provider's package.

---

## 6. Dependency injection

- **Hilt** with **KSP** (no kapt).
- `@HiltAndroidApp` on `OpenTuneApplication`, `@AndroidEntryPoint` on `MainActivity` and `OpenTunePlaybackService`, and `@HiltViewModel` for ViewModels.
- Bind interfaces with `@Binds` in `abstract` modules. Use `@Provides` only for third-party objects.
- Providers are registered through **multibinding** (`@IntoSet`), so adding a provider never means editing the registry. `ProviderModule` declares `@Multibinds Set<CatalogProvider>`, so the set is legal while it is still empty.
- Current modules: `CoroutinesModule`, `TimeModule` (`core/di`); `DatabaseModule`, `DataStoreModule`, `NetworkModule` (`@Provides`, third-party objects) and `RepositoryModule` (`@Binds` for the five repository interfaces, including playback settings) in `data/di`; `ProviderModule` in `provider/di`; `YouTubeModule` in `provider/youtube` (the first registered provider, 3D.6); `PlaybackModule` in `playback/di`, which `@Provides` the `@StreamUpstream` HTTP data source factory and the `@ForegroundServiceTimeout` value. Instrumented tests use Hilt's test runner (`HiltTestRunner`) and replace `DataStoreModule`, `PlaybackModule` and `YouTubeModule` with `@TestInstallIn` modules (§11). Repositories, the registry and DAOs are singletons.
- Qualified constructor parameters use `@param:Qualifier` (e.g. `@param:ProviderSettingsDataStore`), which is the annotation target Kotlin 2.4 expects.
- Nothing in the running app consumes the Phase 2 bindings yet (that starts with the Phase 4 ViewModels). Hilt still checks the whole graph at compile time.

---

## 7. UI

- Jetpack Compose with Material 3, dynamic color on API 31+, and a fallback to the OpenTune palette.
- **Navigation Compose** with type-safe `@Serializable` routes. A single activity. Bottom navigation: Home, Search, Library. Now Playing is a full-screen destination or an expandable sheet over the mini-player.
- **Coil 3** (`coil-compose` + `coil-network-okhttp`) for artwork.
- **Icons:** Material Symbols copied as vector drawables into `res/drawable/ic_*.xml`, with no `material-icons` dependency. Don't set `android:tint="?attr/colorControlNormal"`: the project has no AppCompat, and Compose's `Icon` applies tint itself.
- **Navigation:** routes live in `ui/navigation/Routes.kt`. Bottom-bar tabs are the `TopLevelDestination` enum. Switching tabs uses `popUpTo(start) { saveState = true }`, `launchSingleTop` and `restoreState`, so each tab keeps its own back stack.
- Every screen has `@Preview`s driven by fake `UiState`s. Strings go in `strings.xml`. Content descriptions are required on interactive icons and artwork.
- Edge-to-edge (`enableEdgeToEdge()`) with correct inset handling.

---

## 8. Music provider architecture

Catalogue **metadata** and audio **playback** are separate concerns, provided by separate interfaces.

### 8.1 Catalogue contracts (implemented in Phase 2, `provider/api`)
```kotlin
interface CatalogProvider {
    val id: ProviderId                 // stable, lower-case kebab-case; also a persistence key
    val displayName: String
    suspend fun checkHealth(): ProviderHealth            // must not throw
    suspend fun search(query: String, types: Set<SearchType>, limit: Int): AppResult<CatalogSearchPage>
}

// Optional capabilities are separate interfaces a provider implements only if it truly supports them.
interface SearchSuggestionsCapability {
    suspend fun searchSuggestions(query: String): AppResult<List<String>>
}
```
- `CatalogProvider.capabilities` is **derived** from the interfaces a provider implements (SEARCH always, plus SEARCH_SUGGESTIONS for `SearchSuggestionsCapability`), so declared and real capabilities can't drift apart. New operations (artist, album, home feed) get their own capability interface when the first provider supports them.
- `CatalogSearchPage` holds `CatalogSong`s (one `ProviderRef`, no Melofy id), `Artist`s, `Album`s and `Playlist`s. The repository turns `CatalogSong` into `Song` (§4.1).
- **Domain models:** `Song` (`SongId`, title, `ArtistCredit`s, optional `AlbumCredit`, `Duration`, `Artwork`, `refs: Set<ProviderRef>`), `Artist`, `Album`, `Playlist`. Constructors validate input (no blank titles or ids, at least one ref). `ProviderId` is a validated value class.
- **`ProviderRef(providerId, externalId)`:** every catalogue entity carries the refs that identify it at its source(s). Cross-provider matching (ISRC, MusicBrainz IDs) comes later.

### 8.2 ProviderRegistry (implemented)
- Holds every injected `CatalogProvider` and fails fast on duplicate ids.
- `providers: Flow<List<RegisteredProvider>>` combines each provider's info, saved `ProviderSetting` (DataStore) and last known `ProviderHealth`.
- `enabledProviders()` and `enabledProvidersWith<T>()` (filter by capability interface) return enabled providers ordered by priority, then id.
- `setEnabled`, `setPriority`, `reportHealth`, and `refreshHealth()`, which checks every provider in parallel; a provider that throws is marked `Unavailable`.

### 8.3 CatalogRepository (implemented, `DefaultCatalogRepository`)
- `search(query, types)` returns a `Flow<CatalogSearch>`. All enabled providers are searched **in parallel**, and a new snapshot is emitted each time one answers, fails or times out. The flow completes when all have finished.
  - The first emission lists every provider as pending. Results are merged in priority order.
  - Each provider gets **10 s** (`PROVIDER_TIMEOUT`); a timeout becomes `AppError.Network` for that provider only. Up to 20 results per type.
  - A failure in one provider never hides results from the others (**partial results**). Successes report `Available` health and failures `Degraded`.
  - `CatalogSearch.status`: `NO_PROVIDERS`, `LOADING`, `EMPTY`, `SUCCESS`, `PARTIAL` (results plus failures) or `FAILED`. A blank query gives `EMPTY` without asking providers.
- `searchSuggestions(query)` asks providers with `SearchSuggestionsCapability` in parallel, merges them in priority order, removes case-insensitive duplicates, keeps 10, and ignores failures.
- Search history is a separate repository (`SearchHistoryRepository`: record, remove, clear, observe recent).

### 8.4 Playback contracts (implemented in Phase 3A, `provider/api`, `provider/registry`, `provider/resolver`)
```kotlin
interface PlaybackProvider {
    val id: ProviderId                                  // same id as the provider's CatalogProvider, if it has one
    val displayName: String
    suspend fun checkHealth(): ProviderHealth           // must not throw
    fun canPlay(ref: ProviderRef): Boolean              // normally true only for refs of its own id; must be fast
    suspend fun resolve(ref: ProviderRef, quality: AudioQuality): AppResult<StreamInfo>  // NotFound = not here, Network = retryable
}
data class StreamInfo(val uri: String, val headers: Map<String, String> = emptyMap(), val mimeType: String? = null, val expiresAt: Instant? = null)

interface LyricsProvider { /* later phase */ }
```
- Catalogue metadata access **never** implies permission to play. Playback contracts stay in their own interfaces, and the catalogue code has no playback dependency. A provider offering both implements both interfaces under one `ProviderId`.
- **Playback settings are independent of catalogue settings.** `PlaybackProviderSettingsRepository` has the same shape as `ProviderSettingsRepository`, but `DataStorePlaybackProviderSettingsRepository` stores it in its own DataStore file, `playback_provider_settings` (qualifier `@PlaybackProviderSettingsDataStore`). It reuses the same key format and parsing. Disabling a provider for playback never touches its catalogue setting, and the reverse.
- `PlaybackProviderRegistry` works like `ProviderRegistry`: a Hilt `@Multibinds Set<PlaybackProvider>` (declared in `ProviderModule`, empty until a provider is approved), its own settings and health, priority order, `setEnabled`, `setPriority`, `reportHealth` and `refreshHealth`. Both registries share `provider/registry/ProviderSettingRules.kt`: the default setting (enabled, priority 100), priority-then-id ordering, and a health check that treats a throwing provider as `Unavailable`. Adding or removing a provider never touches the resolver or the Media3 code.
- `PlaybackResolver.resolve(refs, quality): StreamResolution` (`Resolved(ref, stream)` or `Unavailable(PlaybackFailure)`):
  - Candidate sources: every enabled playback provider in priority order, each with the song's refs (duplicates removed) it `canPlay`. A provider whose `canPlay` throws is skipped.
  - For each source, a fresh cached stream is used first. Otherwise the provider gets 10 s (`PROVIDER_TIMEOUT`). A `Network` error is retried once after 500 ms; other errors are not retried. A provider that throws counts as `Unexpected`. Cancellation is always passed on.
  - The first success is cached and marks the provider `Available`. Timeouts and errors other than `NotFound` mark it `Degraded`. `NotFound` ("not on this provider") leaves health alone.
  - Failure reasons (`domain/model/PlaybackFailure.kt`): `NoPlayableSource` (no enabled provider can play any ref) or `AllSourcesFailed(attempts)`, with one `SourceFailure.Failed(ref, error)` or `SourceFailure.TimedOut(ref)` per source, in order. These are kept out of `AppError` because only playback needs them.
  - `invalidate(ref)` drops cached streams (for HTTP 403/410 during playback, wired in 3B).
  - `warmUp()` (3D.6): every enabled provider that implements the optional `PlaybackWarmUpCapability` does its one-time setup, in parallel, each within `WARM_UP_TIMEOUT` (20 s). Failures, timeouts and throwing providers are ignored and never change health; cancellation is passed on. It returns the ids that warmed up. Warming up never resolves a song or caches a stream.
- `StreamCache` (in memory only, injected `Clock`): keyed by (`ProviderRef`, `AudioQuality`); kept until `expiresAt` minus 60 s, or 30 minutes when the expiry is unknown; at most 200 entries, dropping the soonest-expiring ones. Stream URLs are never written to disk.
- Not in 3A: matching across providers (3E, §8.5), Media3 wiring (3B), and any real provider. Two concurrent resolves of the same song may both call the provider; that is acceptable for now.
- Each provider is self-contained in its own package: client, DTOs, mappers and a Hilt module. Providers never import each other, and third-party library types (e.g. InnerTubeX) never leave the provider's package.

### 8.5 Multi-provider fallback (Phase 3E, planned, not implemented)
When a song can't be played through its own provider, Melofy looks for **the same recording** elsewhere and never substitutes a doubtful match without saying so.

1. **Direct refs first.** `PlaybackResolver` tries each of the song's `ProviderRef`s whose provider is enabled and `canPlay` it, in priority order. Per-provider timeout 10 s. A `Network` failure is retried once; `NotFound` is not retried.
2. **Matching.** If every direct ref fails, the resolver asks other enabled providers that offer both catalogue and playback. It searches them through their existing `CatalogProvider.search` (types = SONG), reusing Phase 2 code instead of duplicating it. There is a total time budget for the whole song (planned 20 s).
3. **Validation.** `TrackMatcher` (pure Kotlin, unit-tested) scores each candidate:
   - **ISRC:** if both sides have one, equal means a match and different means rejected.
   - **Otherwise:** normalised title (strips "(Official Video)", "feat. …" and similar), artist overlap, and a duration tolerance (planned ±3 s or ±2 %). A matching album adds confidence.
   - **Version markers reject a candidate** when the source doesn't have the same marker: remix, live, cover, instrumental, karaoke, acoustic, sped up / slowed, nightcore, edit, demo, and similar.
   - Only candidates above a high confidence threshold (planned 0.85, tuned with tests) are accepted. Duplicate candidates (same `ProviderRef`) are merged.
4. **Accepted match.** Its `ProviderRef` is added to the song's existing `SongId` in `song_identity` (the table already allows many refs per song), so the search isn't repeated. A failed search is remembered in memory for a while.
5. **No confident match.** The song is reported as unavailable with the reason (no provider, not playable, no confident match, timeout). It is never silently replaced.
- **Stream cache:** keyed by (`ProviderRef`, quality), kept until `expiresAt` minus a safety margin, read from the injected `Clock`. An HTTP 403/410 during playback drops the cache entry and resolves once more.
- **Honest limits:** YouTube results rarely carry ISRCs, and the alternative catalogues are mostly independent or Creative Commons music. Fallback for mainstream songs will usually end in "unavailable".

### 8.6 Provider findings (researched 2026-12-08, official sources)
Every provider needs separate approval before its adapter is written. JioSaavn is excluded.

| Provider | Access | Catalogue / playback | Matching data | Obligations and limits | Status |
|---|---|---|---|---|---|
| YouTube (InnerTubeX v0.13.2) | Undocumented InnerTube API through the library; no key | Both | Title, artists, album, duration; ISRC usually absent | GPL-3.0 (InnerTubeX "version 3"; QuackJS GPL-3.0-only), see decision 8. YouTube terms prohibit this access, and stream URLs come from the library's player-cipher decoding (accepted, black box only, principle 1). No `TokenProvider`, no sign-in, no SABR; some tracks will fail. URLs expire (`ExtractedStream.expiresAt`) | **Primary provider**, accepted by the maintainer for 3D; registered for catalogue and playback since 3D.6 (§8.7) |
| Audius | Public REST API (`api.audius.co/v1`), read access worked without a key in testing | Both (`is_streamable`, `access.stream`, `stream_conditions` for gated tracks) | Title, duration, `isrc` (often empty), `license` | User-uploaded content, which may include uploads the uploader has no rights to. API terms and attribution rules still to be verified | Candidate for 3E |
| Jamendo | Official API v3.0, `client_id` from the developer portal (from `local.properties`, never committed) | Both (`audio` URL; mp31/mp32/ogg/flac) | Title, artist, album, duration; no ISRC | Free for non-commercial use only; about 35,000 requests a month; must credit the artist and Jamendo and link to each track; no caching or offline; no "Jamendo" in Melofy's branding; Creative Commons licence shown per track | Candidate for 3E |
| Internet Archive | Official Metadata API; no key for public reads; descriptive User-Agent required; honour 429 / `Retry-After` | Both, only for items whose `licenseurl` is Creative Commons or public domain (that field is set by the uploader) | Title, creator, per-file runtime, sometimes MusicBrainz ids; no ISRC | Search API and full terms still to be verified | Candidate for 3E (supplementary) |
| JioSaavn | No official public developer API found. Its terms forbid access "through any automated or unofficial means" | n/a | n/a | n/a | **Excluded**; unofficial wrappers are not used |
| Others noted earlier | Radio Browser (internet radio), MusicBrainz + Cover Art Archive (metadata and art), LRCLIB (lyrics) | Not music playback for songs | n/a | n/a | Later phases, separate approval |

**3D.2 live probe (2026-12-08, API 37 emulator, InnerTubeX v0.13.2, one run; a snapshot, not a guarantee):**
- InnerTubeX needs the caller's Ktor client to have `ContentNegotiation` with JSON (`encodeDefaults = true`); it fails before sending otherwise. Search and suggestions return raw responses; there is no parsed song model. In a `WEB_REMIX` songs-filtered search, each `musicResponsiveListItemRenderer` row holds the title (column 1), "artist • album • m:ss" (column 2) and `playlistItemData.videoId`.
- `ContentHints(wantVideo = false).withStreamCapabilities(allowHls, allowSabr, allowBoundedRange, allowProgressive)`; the defaults are HLS, SABR and bounded range on, progressive off. `ContentHints.withPremium` exists and is never used (principle 1).
- With no `TokenProvider`, HLS and SABR off: 6 of 6 songs resolved through the `VISIONOS` client to single-file audio (5 × itag 251 Opus/WebM, 1 × itag 140 AAC/MP4, about 143–163 kbps), with no extra headers, `requireBoundedRange = false`, a known content length and `expiresAt` about 29 minutes ahead. Byte ranges at the start and the middle both returned `206`. First resolve about 1.6 s (cold), then about 0.2 s.

### 8.7 YouTube provider (Phase 3D, done 2026-12-08, awaiting review, `provider/youtube`)
- **Identity:** `ProviderId("youtube")`, display name "YouTube Music". Song refs use the video id; artist refs the channel id; album refs the album browse id (all under the same provider id).
- **HTTP:** `createYouTubeHttpClient(engine)` builds a client separate from the shared one: OkHttp in production (`@YouTubeHttpClient`, from `YouTubeModule`), Ktor's MockEngine in tests. It has `ContentNegotiation` with `youTubeJson()` (`encodeDefaults = true`, needed by InnerTubeX's request bodies), the same timeouts as §5.1, and `expectSuccess` off, because InnerTubeX checks statuses itself.
- **Errors:** `youTubeApiCall { }` is `safeApiCall` plus InnerTubeX's `InnerTubeHttpException(operation, status)`, whose status maps exactly like §5.1 (404/410 → NotFound, 408/429/5xx → Network, other → `Unexpected("HTTP <code>")`).
- **Catalogue (3D.3):** `YouTubeCatalogProvider` implements `CatalogProvider` and `SearchSuggestionsCapability`.
  - `search` asks `WEB_REMIX` with YouTube Music's "Songs" filter (`SONGS_FILTER`) and returns songs only; artist, album and playlist results are empty for now. No request is sent when `SONG` isn't asked for or the query is blank.
  - `YouTubeSearchMapper` reads the raw JSON tree (no InnerTubeX models), on the `@DefaultDispatcher`. Rows it can't read (no video id or title) are skipped. Artists come from the runs before the first " • " (", " and " & " separators dropped; unlinked names keep a null ref); the album is the run linking to an album page; the duration is the last part if it reads `m:ss` or `h:mm:ss`; the artwork is the largest thumbnail (search results only offer 60 and 120 px), and `largeArtworkUrl` rewrites its `=wN-hN` size suffix to `=w544-h544` on YouTube image hosts (`googleusercontent.com`, `ggpht.com`) only; other URLs are left alone. One live check returned a 544 × 544 JPEG.
  - Suggestions: the plain `searchSuggestionRenderer` texts only; YouTube's rich song and artist suggestions are ignored.
  - `checkHealth` (shared with playback, `checkYouTubeHealth`): a suggestions request; network failure → `Unavailable`, other failures → `Degraded`.
- **Playback (3D.4):** `YouTubePlaybackProvider` implements `PlaybackProvider` and `PlaybackWarmUpCapability`.
  - `canPlay`: only `youtube` refs whose id looks like a video id (11 characters of `A-Z a-z 0-9 _ -`). Other refs get `NotFound` without a request.
  - Extraction goes through Melofy's own `YouTubeStreamExtractor` interface, so tests use a fake. The real one, `InnerTubeStreamExtractor`, calls `InnerTubeExtractor.extract` with `ContentHints(wantVideo = false)` and stream capabilities HLS off, SABR off, bounded range on, progressive on. Quality: `LOW` → `LOW`, `NORMAL` → `AUTO`, `HIGH` → `HIGH`. Extraction runs on the `@DefaultDispatcher`.
  - Only streams Melofy can play are accepted: not SABR, not needing bounded ranges (3D.5 skipped: the probe never saw one), and a mime type that is missing or starts with `audio/`. Anything else, or no stream, is `NotFound`.
  - `StreamInfo`: the URL, the library's headers, the mime type without codec parameters, and `expiresAt`, so the stream cache keeps it until 60 s before YouTube's expiry.
  - Errors: `StreamResolveException` reasons map as `NETWORK` → `Network` (retried once by the resolver); `NO_PLAYABLE_STREAM`, `UNAVAILABLE`, `AGE_RESTRICTED`, `EXPLICIT_UNSUPPORTED`, `NO_MUSIC_VIDEO` → `NotFound` (YouTube's health untouched); `UNKNOWN` → `Unexpected`. HTTP and IO errors map as in `youTubeApiCall`. Cancellation is passed on.
  - Warm-up: `warmUp()` calls InnerTubeX's own `InnerTubeExtractor.prewarm()` through `YouTubeStreamExtractor.prewarm()`. Checked in the library's bytecode: with its default `UnavailableTokenProvider` and no sign-in cookie (`sapisid`), it only loads the player configuration and prepares the library's cipher, which are the same requests the first extraction makes. No token or authenticated fetch.
- **Registration (3D.6):** `YouTubeModule` (in `provider/youtube`) adds `YouTubeCatalogProvider` and `YouTubePlaybackProvider` to the provider sets and builds InnerTubeX like the 3D.2 probe: `InnerTube`, `RemotePlayerConfigStore` with `PlayerConfigRepository.disabled()` (player configuration in memory only, nothing written to disk), `YouTubeCipherService`, `YtConfigParserImpl` and `InnerTubeExtractor`, with no `TokenProvider`. Both use the default settings (enabled, priority 100). Removing the module removes YouTube. Instrumented tests replace it with the empty `testing/NoYouTubeTestModule`, so they never reach YouTube. Nothing in the app connects to the playback service or searches yet (3F, Phase 4), so the running app makes no YouTube request until then; when it does, the first one is the service's warm-up.
- **3D.7 live measurement (2026-12-08, API 37 emulator, Android 17, host Wi-Fi; two hand runs of `YouTubeLivePlaybackTest`, hardening default and `throw`; a snapshot, not a guarantee):** Melofy's own catalogue and playback providers, resolver, cache, HTTP upstream and `PlayerFactory` player, wired by hand like `YouTubeModule`.
  - Search: 5 of 5 queries returned 5 songs with title, artists, album and duration (first query about 2 s, then 0.6–0.9 s). One artist read "Johann Debussy", as YouTube labelled it.
  - Artwork: 5 of 5 `largeArtworkUrl`s returned a **544 × 544** JPEG (56–121 KB) from `yt3.googleusercontent.com`.
  - Playback: 12 of 12 plays started, progressed and seeked (6 per run). Every stream was Opus, 48 kHz stereo. Time from `play()` to playing: **cold** (no warm-up) 2.8–3.9 s; warm-up itself 4.2–5.6 s; **after warm-up** 0.6–1.7 s; **cached stream** 0.84 s. A seek to 60 % played again and moved 1 s on within 2.2–3.2 s.
  - Not measured: the refresh after a real expiry (URLs last about 29 minutes; covered by fake tests), playback through the service with YouTube (tests replace `YouTubeModule`), physical phones.
- **Known limitations (end of 3D):**
  - Only single-file streams: no SABR (kept off, §14), no HLS, no bounded-range streams (3D.5 skipped). Songs YouTube offers only that way are reported as unavailable. Without a `TokenProvider`, clients that need PO tokens are skipped, so some songs will fail, and a YouTube change can break extraction until InnerTubeX is updated (pinned at v0.13.2, updated only with approval).
  - Search returns songs only (no artists, albums or playlists). ISRCs are usually missing, so cross-provider matching (3E) will rarely confirm YouTube songs.
  - Not verified: refresh after a real stream expiry (about 29 minutes; fake tests only), playback through the service with YouTube, Android 17 background-audio compliance outside instrumentation (needs 3F), lock screen and Bluetooth with real streams, physical phones.
  - The warm-up costs 4–6 s of network work every time the service is created, even if nothing is then played.
  - Licence and terms: see principle 1 and decision 8 (§14).

---

## 9. MVP scope

1. Home screen (sections fed by catalogue providers and saved items)
2. Search (tracks and artists, debounced, provider-aware)
3. Domain models: `Song`, `Artist`, `Album` (minimal), `ProviderRef`, `QueueItem`
4. Provider abstraction: contracts, registry and resolver with multi-provider fallback, with YouTube (InnerTubeX) as the first provider
5. Playback: MediaSessionService + ExoPlayer, background streaming playback and a notification
6. Queue: play now, play next, add, reorder, remove, shuffle, repeat
7. Mini-player
8. Now Playing screen (artwork, seek bar, controls, queue access)
9. Favourites
10. Library of saved streaming items (favourites, recently played)

Out of MVP: local music files (never planned), lyrics, downloads/offline caching of remote streams, crossfade, playlist editing beyond basics, Google sign-in, Spotify playlist import, Android Auto, Chromecast, equalizer, accounts or sync.

---

## 10. Development phases

Each phase ends with a green build, passing tests, and a review with the maintainer.

1. **Foundation:** dependency and toolchain updates (approved list), Hilt app wiring, package skeleton, dispatchers and result types, navigation shell, CI (build + unit tests + lint, pending decision 7).
   *Implemented on `feature/foundation` (2026-12-08), except CI:* Hilt wiring, `core/common` (dispatchers, scope, `AppResult`), the navigation shell (Home/Search/Library tabs with placeholder screens, previews and an instrumented navigation test). The Room database and DataStore were moved to Phase 2: Room can't compile a database with no entities, and a placeholder table would only be removed later.
2. **Catalogue:** Room database (schema export, first real entities) and DataStore, domain models, provider contracts, registry, catalogue repository, search logic, shared HTTP client. Tests for the registry and mapping.
   *Complete on `feature/catalogue` (commit `a5a00ae`, pushed 2026-12-08):* order 2C (domain models, song identity) → 2D (contracts, registry, DataStore settings) → 2E (catalogue repository) → 2A (Room: `song_identity`, `search_history`, schema export, migration tests) → 2B (Ktor client, `safeApiCall`) → 2F (this document). No real provider is registered, and no playback or UI code was added.
3. **Streaming playback engine**, on `feature/playback` (created from `feature/catalogue` at `a5a00ae`). Streaming only; no UI, sign-in, Spotify, downloads or crossfade.
   - **3.0 Preparation:** scope correction, provider research, this document. *Done 2026-12-08.*
   - **3A Playback contracts and resolver:** `PlaybackProvider`, `StreamInfo`, separate playback settings, `PlaybackProviderRegistry`, `PlaybackResolver` (timeouts, retry, expiry-aware cache, clear failure reasons). Pure Kotlin, no new dependencies, unit-tested with fakes (§8.4). *Done 2026-12-08, awaiting review.*
   - **3B Media3 engine:** `media3-exoplayer`, audio focus, pause when headphones are unplugged, `SongStreamDataSource` with one-time refresh and cancellation, `StreamLoadErrorPolicy` and `PlayerFactory`. Adds `INTERNET` (§3.1). Network wake mode and `WAKE_LOCK` moved to 3C. *Done 2026-12-08, awaiting review.*
   - **3C Background playback:** `OpenTunePlaybackService`, `MediaSession`, notification and lock-screen controls (`media3-session`). Adds the foreground-service permissions, `WAKE_LOCK`, network wake mode and the service. Only Melofy's own verified controller can add items (§3.2). *Done 2026-12-08, awaiting review. Android 17 compliance outside instrumentation and the physical-phone checks are not verified yet (§3.2).*
   - **3D YouTube provider (primary):** InnerTubeX adapter (catalogue and playback) in `provider/youtube`, through the library's public `InnerTube` and `InnerTubeExtractor` APIs only, with no `TokenProvider`, sign-in or SABR (principle 1). Tested with saved responses, then real playback measured on the emulator and reported separately. *Done 2026-12-08, awaiting review: 3D.1–3D.4, 3D.6 (registration, warm-up) and 3D.7 (live measurement, §8.7); 3D.5 (bounded ranges) skipped because no stream needed it. Non-instrumented Android 17 compliance and physical phones are still not verified.*
   - **3E Alternative providers and fallback:** approved adapters from §8.6, `TrackMatcher`, and fallback (§8.5).
   - **3F Queue and controller:** `PlaybackController`, queue operations, shuffle, repeat, error recovery.
   - **3G Persistence:** Room version 2 (`queue_item`, `playback_state`), migration 1→2 with test, restore and playback resumption.
   - **3H Verification and documentation.**
   - Testing uses synthetic providers and generated test audio (a debug-only tone source, no files). Saved responses are used for provider tests. No live requests run in automated tests.
4. **UI:** Home, Search, Artist, Library, MiniPlayer, Now Playing, queue sheet.
5. **Persistence:** favourites, saved items, recently played, settings, migration tests.
6. **Lyrics:** `LyricsProvider`, synced-lyrics model, Now Playing integration.
7. **Integrations:** additional approved remote providers, then MediaLibraryService/Android Auto, Cast and similar, each as an individually approved decision.

Do not start a phase's work before the previous phase is accepted, unless the maintainer says otherwise.

---

## 11. Coding rules

- **Small units.** Aim for files under ~300 lines and functions under ~40 lines. Split by responsibility, not by line count alone.
- **Clear naming.** Use `XScreen`, `XViewModel`, `XUiState`, `XRepository` / `XRepositoryImpl` (or `Default/Room/Offline` prefixes when there are several), `XDao`, `XEntity`, `XDto`, `XProvider`, and `toDomain()` / `toEntity()` mappers. No abbreviations other than well-known ones (`id`, `url`, `ui`, `db`).
- **No duplicated logic.** Shared behaviour goes in `core/common`, a use case or a shared composable.
- **No unnecessary dependencies.** Every new library needs a stated reason and maintainer approval, and goes through `gradle/libs.versions.toml`. Versions are never hard-coded in build files.
- **Immutability.** Domain models and UI state are `data class`es with `val`s and immutable collections.
- **No `!!`** outside tests. Prefer `sealed` types over boolean flags or nullable status combinations.
- **Testing:**
  - Unit tests are required for business logic: registry, resolver, queue operations, mappers, repositories (with fakes) and ViewModels.
  - Prefer hand-written **fakes** over mocking frameworks.
  - Tools: JUnit, `kotlinx-coroutines-test`, Turbine for Flows, an in-memory Room DB plus `MigrationTestHelper` for database tests, and Compose UI tests for critical flows.
  - Compose UI tests live in `app/src/androidTest`, use `androidx.compose.ui.test.junit4.v2.createAndroidComposeRule` (the v1 rule is deprecated), and select nodes by string resources, not hard-coded text. Example: `ui/OpenTuneAppNavigationTest`.
  - Use `Espresso.pressBack()` for back navigation in tests. It waits for Compose to be idle, while calling `onBackPressedDispatcher` directly can run before navigation state updates.
  - Test names describe behaviour: `` `resolve falls back to next provider when first fails`() ``.
  - Shared JVM fakes live in `app/src/test/.../testing/`: `FakeCatalogProvider`, `FakeSuggestingCatalogProvider`, `FakePlaybackProvider` (queued results, delay, throwing switches, plus the `ref()` / `streamFor()` helpers), `FakeWarmingPlaybackProvider` (a `FakePlaybackProvider` with `PlaybackWarmUpCapability`), `InMemoryProviderSettingsRepository`, `InMemoryPlaybackProviderSettingsRepository`, `InMemorySongIdentityRepository`, `MutableClock`, `CatalogFixtures`. Reuse them before writing new ones.
  - YouTube JVM tests load scrubbed responses through `provider/youtube/YouTubeFixtures` (`app/src/test/resources/youtube/`) and run the real `InnerTube` client on `createYouTubeHttpClient(MockEngine(...))`.
  - Playback emulator fixtures live in `app/src/androidTest/.../playback/testing/`. None of them touch the network.
    - `TestWav`: an in-memory sine-tone WAV.
    - `ScriptedPlaybackProvider`, plus `resolverFor` (builds the real 3A registry, cache and resolver) and `streamAt`.
    - `InMemoryPlaybackSettings`.
    - `FakeHttpUpstream`: serves bytes by URL, honours position and length, returns chosen HTTP errors, and counts opens and closes.
    - `PlaybackTestModule` (`@TestInstallIn`, replaces `PlaybackModule`): a singleton `FakeHttpUpstream` as the `@StreamUpstream`, and a 3 s foreground timeout. `ScriptedProviderTestModule` registers one singleton `ScriptedPlaybackProvider`. `testing/NoYouTubeTestModule` (`@TestInstallIn`, replaces `YouTubeModule` with nothing) keeps YouTube out of every instrumented test.
    - `ServiceTestHarness`: connects a `MediaController` to the real service, runs shell commands through `UiAutomation`, and reads `dumpsys` (service running or in the foreground, media notification, audio-hardening lines for this uid).
  - Instrumented tests run with `com.opentune.app.HiltTestRunner` (`HiltTestApplication`). `testing/TestDataStoreModule` replaces `DataStoreModule` with fresh files for every test, because DataStore allows only one active instance per file in a process.
  - `AssistedDeviceCheckTest` is skipped unless run by hand with `-e melofyAssisted true` (window: `-e melofyAssistedSeconds`, default 180). It plays a long tone through the service, goes to the home screen and logs the player state every 5 s under the tag `MelofyAssisted`, so a person can try the notification, lock screen, headphones and Bluetooth.
  - `provider/youtube/YouTubeLiveProbeTest` makes **live** YouTube requests and is skipped unless run by hand with `-e melofyLiveProbe true` (only with the maintainer's approval). It saves raw responses to the app's `files/youtube-probe/` and logs extraction results under `MelofyProbe`, never stream URLs. Saved responses become JVM fixtures in `app/src/test/resources/youtube/` only after scrubbing: `responseContext` removed, and `visitorData`, `trackingParams` and `clickTrackingParams` set to `REDACTED`.
  - `provider/youtube/YouTubeLivePlaybackTest` (3D.7) also makes **live** requests and is skipped unless run by hand with `-e melofyLivePlayback true` (maintainer's approval only). It searches, checks the 544 px artwork and plays songs through the production player, logging timings under `MelofyLive` and to the app's `files/youtube-live/summary.txt`, never stream URLs or error messages. Run it with `adb shell am instrument -w -e class com.opentune.app.provider.youtube.YouTubeLivePlaybackTest -e melofyLivePlayback true com.opentune.app.test/com.opentune.app.HiltTestRunner` after installing both debug APKs (Gradle's connected run uninstalls the app, which deletes the summary).
  - Network code is tested only with Ktor's `MockEngine` (`createHttpClient(MockEngine(...), ...)`). **Tests never make live requests.**
  - Room DAO, persistence and migration tests are instrumented (`app/src/androidTest/.../data/local/`) and run on the emulator. They mostly use an in-memory database; `SongIdentityPersistenceTest.mappingsSurviveReopeningTheDatabase` reopens a file-based one to prove mappings survive a restart.
  - Instrumented test names are camelCase sentences (`mappingsSurviveReopeningTheDatabase`), because Android doesn't accept spaces in method names below API 30. Backtick names are for JVM unit tests only.
  - DataStore tests use a temporary file and a test scope.
- **Formatting:** official Kotlin style (`kotlin.code.style=official`). Adding ktlint or detekt is a Phase 1 decision.
- Before reporting work as done, run `./gradlew assembleDebug testDebugUnitTest lint` (Windows: `gradlew.bat ...`) and report the real result. Run `assembleRelease` too when a change could affect R8 (reflection, serialization, DI). Run `connectedDebugAndroidTest` when UI, navigation or database code changes and a device or emulator is connected. At the end of a phase, run all of them together: `gradlew.bat clean assembleDebug assembleRelease testDebugUnitTest lint connectedDebugAndroidTest`.
- On this machine `java` isn't on PATH. From a terminal, set `JAVA_HOME` to Android Studio's JBR first (PowerShell: `$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"`).

---

## 12. Git and collaboration rules

- **Never overwrite, delete, revert or discard the maintainer's work** (files, branches, uncommitted changes, stashes) without explicit permission. Check `git status` before any operation that touches many files.
- Never force-push, rewrite published history, or change Git config without permission.
- Commit or push only when asked. Work on a feature branch (`feature/<topic>`, `fix/<topic>`), not directly on `master`, unless told otherwise.
- Keep each change focused on one concern. Don't mix refactors with features, and don't reformat unrelated code.
- Commit messages are imperative and scoped, for example `playback: persist queue position on pause`.
- Explain every important change: what changed, why, and any follow-up needed. Call out new dependencies, schema changes, manifest or permission changes, and build-config changes explicitly.
- Never commit secrets, `local.properties`, keystores or API keys.
- Build configuration (Gradle files, version catalog, SDK and JDK settings, manifest permissions) is changed only with approval.

---

## 13. Build baseline (updated 2026-12-08, Phase 3D on `feature/playback`)

| Item | Value | Notes |
|---|---|---|
| Gradle wrapper | 9.6.0 | |
| AGP | 9.5.3 | Uses AGP 9 built-in Kotlin, so no `kotlin-android` plugin |
| Kotlin (compose + serialization plugins) | **2.4.21** | Upgraded from 2.2.10 in Phase 2. **Don't go to 2.5.x yet:** Hilt/Dagger 2.61 (newest) reads Kotlin metadata only up to 2.4.0 and fails with "Provided Metadata instance has version 2.5.0". Retry once a Hilt release supports 2.5 |
| KSP | 2.3.15 | Used by Hilt and Room |
| Gradle daemon JVM | toolchain 25 | Android Studio's bundled JBR is 25.0.4 |
| `compileSdk` / `targetSdk` | 37 / 37 | |
| `minSdk` | **26** | Approved and applied |
| Java / Kotlin JVM target | **17** | Set only in `compileOptions`. AGP's built-in Kotlin derives `jvmTarget` from it (verified: class files are version 61). Don't add a separate `kotlin { jvmTarget }` block |
| Compose BOM | **2026.09.00** (Compose 1.12.1) | **Pinned.** BOM 2026.11.01 and later (Compose 1.13) need compileSdk 37.1, which is a separate decision (see §14) |
| `core-ktx` / `lifecycle-runtime-ktx` / `activity-compose` | 1.19.1 / 2.11.1 / 1.13.0 | Updated from the template pins |
| `androidx.test.ext:junit` / `espresso` / JUnit | 1.3.0 / 3.7.0 / 4.13.2 | JUnit 4 kept by decision |
| Hilt | 2.61 (KSP) | `OpenTuneApplication` + `@AndroidEntryPoint MainActivity` |
| Coroutines | 1.11.0 | |
| Navigation Compose | 2.10.2 | Type-safe routes through the kotlinx-serialization plugin |
| Room | 2.8.5 (+ Room Gradle plugin) | Schema dir `app/schemas`. `room-ktx` isn't needed: since Room 2.7 its coroutine APIs are in `room-runtime` |
| DataStore Preferences | 1.3.0 | |
| kotlinx-serialization-json | 1.13.0 | **Keep it in `implementation`.** Without it the test APK resolved serialization-core 1.7.3 (through Navigation), which crashed `room-testing`'s migration helper with `AbstractMethodError`. Ktor needs ≥ 1.11.0 |
| Ktor | 3.6.2 | `client-core`, `client-okhttp`, `client-content-negotiation`, `serialization-kotlinx-json`; test: `client-mock` |
| Turbine | 1.2.1 | Test only |
| R8 | `optimization { enable = true }` for release | `assembleRelease` passes with no extra keep rules (release APK 5.7 MB unsigned since 3D (5,677,952 bytes); 4.9 MB in 3C; 4.2 MB in 3B; 3.2 MB before Media3) |
| Manifest | `android:name=".OpenTuneApplication"`. `INTERNET` (3B). `WAKE_LOCK`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PLAYBACK` and `OpenTunePlaybackService` (3C). `allowBackup=true` | See §3 and §3.2. The backup policy is an open decision |
| Tests | 144 unit tests (3D.6) and 50 instrumented tests (plus 3 skipped hand-run checks), all passing on the Pixel 5 AVD (Android 16) and on the API 37 AVD (Android 17, hardening default, `enable` and `throw`) as of Phase 3C; 3D.8 clean run (2026-12-08) on both AVDs: 50 passed, 3 skipped on each | 3D.3/3D.4: YouTubeSearchMapper 12, YouTubeCatalogProvider 9 (MockEngine + scrubbed fixtures), YouTubePlaybackProvider 13, YouTubeResolverIntegration 6 (fake extractor in the real registry, resolver and cache); 3D.6: PlaybackResolverWarmUp 5. Instrumented 3D.2: YouTubeLiveProbe 1 (skipped unless `-e melofyLiveProbe true`); 3D.7: YouTubeLivePlayback 1 (skipped unless `-e melofyLivePlayback true`). Unit: AppResult 6, DomainModel 6, ProviderRegistry 9, DefaultCatalogRepository 12, DataStore settings 4, SafeApiCall 10, template 1; 3A: PlaybackResolver 20, PlaybackProviderRegistry 10, StreamCache 7, playback DataStore settings 2; 3B: SongUri 4; 3C: ControllerAccessPolicy 8. Instrumented: 3C: PlaybackServiceLifecycle 6, OpenTuneSessionCallback 8, BackgroundAudioMatrix 1, AssistedDeviceCheck 1 (skipped unless `-e melofyAssisted true`); 3B: SongStreamDataSource 15, PlayerPlayback 4; navigation 3, song identity 5, search history 5, migrations 2, template 1 |
| Lint | 0 errors, 12 warnings | `ExportedService` on the playback service is suppressed with a reason (§3). The remaining warnings come from the template (unused template colors, a redundant activity label, `mipmap-anydpi-v26` now unnecessary with minSdk 26) or are newer-version notices |

### Dependency plan (added through the version catalog in the phase that first needs each one)
| Purpose | Artifacts | Phase |
|---|---|---|
| Annotation processing | KSP Gradle plugin | 1 ✅ |
| DI | `hilt-android`, `hilt-compiler` (KSP), Hilt Gradle plugin | 1 ✅ |
| DI testing | `hilt-android-testing` (androidTest) + `hilt-compiler` through `kspAndroidTest`, for the service tests | 3C ✅ |
| DI + navigation | `androidx.hilt:hilt-navigation-compose` | with the first `@HiltViewModel` (2/4) |
| Lifecycle / Compose | `lifecycle-viewmodel-compose`, `lifecycle-runtime-compose` | with the first ViewModel (2/4) |
| Navigation | `navigation-compose` + `kotlinx-serialization` plugin | 1 ✅ |
| Serialization runtime | `kotlinx-serialization-json` | 2 ✅ |
| Coroutines | `kotlinx-coroutines-android` | 1 ✅ |
| Coroutine/Flow testing | `kotlinx-coroutines-test`, `turbine` | 2 ✅ |
| Database | `room-runtime`, `room-compiler` (KSP), Room Gradle plugin (schema dir); test: `room-testing` | 2 ✅ |
| Settings | `datastore-preferences` | 2 ✅ |
| Networking | `ktor-client-core`, `-okhttp`, `-content-negotiation`, `-serialization-kotlinx-json`; test: `ktor-client-mock` | 2 ✅ |
| Network logging | `ktor-client-logging` (debug only) | when the first remote provider needs it; not added yet |
| Playback | `media3-exoplayer` 1.11.1 (3B ✅, brings Guava 33.3.1-android), `media3-session` 1.11.1 (3C ✅). `media3-test-utils` is **not** used: it brings Mockito, Truth and OkHttp 4 MockWebServer. Tests use hand-written fakes instead. Latest stable as of 2026-12-08; 1.12.0 is still a release candidate. **Not planned:** `media3-datasource-okhttp` (built for OkHttp 4.12, while Ktor brings OkHttp 5.5), `media3-exoplayer-hls` (only if a provider needs it), `media3-ui-compose` (Phase 4) | 3 |
| YouTube | `com.github.MetrolistGroup.innertubex:innertubex:v0.13.2` from **JitPack** (a new repository, restricted to the `innertubex` and `quackjs` groups). Brings `quackjs` 0.1.4 (GPL-3.0), Ktor client core 3.6.0 (resolves to our 3.6.2), serialization 1.12.0 (resolves to 1.13.0), coroutines 1.11.0. Its Android classes are **Java 21 bytecode** (QuackJS: Java 17). 3D.1 trial: compiles and dexes with Melofy's Java 17 target; both libraries call only platform APIs available on API 26; no native code, no consumer R8 rules, no manifest entries. Pinned exactly; updated only with approval | 3D.1 ✅ (added, not used yet) |
| Images | `coil-compose`, `coil-network-okhttp` (Coil 3) | 4 |
| Icons | none: vector drawables in `res/drawable` (§7) | n/a |

Deliberately excluded: Retrofit (Ktor approved), Gson or Moshi (kotlinx.serialization is used instead), RxJava, LiveData, kapt, mocking frameworks (unless approved), and Accompanist (superseded).

---

## 14. Decisions

### Approved (2026-12-08)
Items 2 and 3 were applied in Phase 1. JUnit 4 is kept for now (decision 6 below is still open).
1. **Networking: Ktor Client** (OkHttp engine) + kotlinx.serialization. Retrofit is not used.
2. **`minSdk` = 26** (raised from 24).
3. **Java/Kotlin bytecode target = 17**, set through `compileOptions`. Kotlin follows it automatically (§13).
4. **Single `:app` module** with strict package layering now. Split into Gradle modules after the MVP (§2).

### Approved in Phase 2 (2026-12-08)
- **Kotlin 2.4.21**, as an isolated commit (2.5.x is blocked, see decision 11).
- **`Song`, not `Track`,** is the domain name for a playable piece of music.
- **Stable Melofy `SongId`** (generated UUID) kept apart from provider ids in `song_identity`, never derived from the first `ProviderRef` (§4.1). No cross-provider matching yet.
- **Optional provider features are capability interfaces**, and capabilities are derived from them (§8.1).
- **Room tables in Phase 2: `song_identity` and `search_history` only**, with schema export and migration-test infrastructure.
- **Provider settings in DataStore**, not Room (§4.3).
- **On-device (MediaStore) provider moved to Phase 3**, later dropped by the Phase 3 streaming-only decision. Phase 2 registers no real provider.
- **Shared Ktor client and `safeApiCall`** with no new `AppError` cases (§5.1).
- **Phase order:** 2C → 2D → 2E → 2A → 2B → 2F.
- **Default-branch change deferred** (§1).

### Approved for Phase 3 (2026-12-08)
- **Streaming only.** No local music, MediaStore or local audio permissions, ever in the current roadmap. MVP and phases updated.
- **YouTube through InnerTubeX** is the primary catalogue and playback provider, for a personal, non-commercial project. Confirmed again for 3D: the library's own stream extractor (including its internal player-cipher decoding) may be used as a black box; Melofy adds no PO-token generation, cipher code, sign-in or other bypass (§1, principle 1).
- **Multi-provider architecture with fallback** to the same recording only (§8.5).
- **ExoPlayer owns the live queue; Room keeps a restore copy** (schema version 2). Queue items never store stream URLs.
- **Synthetic providers and generated audio** for engine tests; real-world results reported separately.
- **Branch:** `feature/playback` from `feature/catalogue`.
- **SABR stays off** (confirmed after the 3D review, 2026-12-08): single-file streams played every measured song, SABR would need a new streaming client in the player, and YouTube usually expects a PO token with it. Revisit only if single-file streams start failing. PO-token generation stays excluded (principle 1).

### Open (need maintainer approval)
5. Which alternative providers to build in 3E (Audius, Jamendo, Internet Archive; JioSaavn is excluded, §8.6). Each also needs its remaining terms checks.
6. Testing stack: JUnit 4 (current template) or a move to JUnit 5. Also whether to allow a mocking library.
7. Static analysis: ktlint and/or detekt, and a CI provider (GitHub Actions assumed).
8. **Open-source licence and distribution (a real decision, checked 2026-12-08 at the 3D review; not legal advice).** No `LICENSE` file exists yet, so Melofy's own code is "all rights reserved" by default.
   - **What the release APK contains (`releaseRuntimeClasspath`, 3D):** InnerTubeX v0.13.2, declared "GNU General Public License, version 3" in its POM and `GPL-3.0` on GitHub (it does not say "only" or "or later"), and QuackJS 0.1.4, declared **GPL-3.0-only** (pure Kotlin, no JS engine or native code; its third-party notices cover test fixtures and the Gradle wrapper, not shipped code). InnerTubeX brings nothing else new: Ktor, kotlinx serialization, coroutines and the Kotlin stdlib were already there. Everything else is Apache-2.0 (AndroidX including Media3, Kotlin and kotlinx, Ktor, OkHttp, Okio, Guava, Dagger/Hilt, jspecify, jsr305, javax/jakarta.inject, and Ktor's kaml, snakeyaml-engine-kmp and urlencoder-lib) or MIT (slf4j-api). Apache-2.0 and MIT can be combined into a GPL-3.0 work; the result must be GPL-3.0 (version 3 only, because of QuackJS).
   - **When duties apply:** GPL obligations start when the APK is *conveyed*: given to anyone else in any way (a friend, a sideload link, GitHub Releases, a CI artifact anyone can download, an app store). Then Melofy as a whole must be under GPL-3.0, with the complete corresponding source (including build scripts) offered, the GPL text and the Apache NOTICE files included (the InnerTubeX and QuackJS archives ship no licence texts, so Melofy would have to add them), and no extra restrictions.
   - **What a private build does not settle:** YouTube's terms forbid this kind of access whatever the licence (principle 1); the licence only governs copying the code. The committed test fixtures are YouTube responses (song metadata and artwork links, scrubbed of tracking and session data), which matters if the repository is ever public. Publishing Melofy's source without InnerTubeX's code does not convey InnerTubeX, but a public repository with no licence is still "all rights reserved".
   - Open: choose a licence. To share the APK while YouTube is included, Melofy's own code needs a GPL-3.0-compatible licence (GPL-3.0-only or GPL-3.0-or-later) and the APK as a whole is then under GPL-3.0. Also decide whether the repository and fixtures may ever be public. No licence is added until the maintainer decides.
12. ~~JitPack as an extra Maven repository.~~ **Approved 2026-12-08 (3D):** added in `settings.gradle.kts`, restricted to the `com.github.MetrolistGroup.innertubex` and `com.github.MetrolistGroup.quackjs` groups.
13. ~~Java target 21 for InnerTubeX.~~ **Not needed so far:** the 3D.1 trial compiled calls into InnerTubeX with the Java 17 target. Revisit only if a later step hits an inlining error.
14. R8 shrinking scope: release `optimization.packageScope` covers only `androidx.**`, `kotlin.**` and `kotlinx.**`, so other libraries (Guava, Ktor, InnerTubeX, QuackJS) ship unshrunk. InnerTubeX added about 722 KB to the release APK (4,939,597 → 5,661,524 bytes; 5,677,952 after 3D.4, unchanged through 3D.7). Widening the scope is a separate build decision.
9. `allowBackup` policy for user data (library and favourites).
10. Move `compileSdk` to 37.1 (needs SDK Platform 37.1 installed) to unlock Compose BOM 2026.11+ (Compose 1.13). Until then the BOM stays pinned at 2026.09.00.
11. ~~Upgrade Kotlin to 2.5.x.~~ **Resolved:** 2.5.0 is blocked by Hilt 2.61. Upgraded to **2.4.21** instead, as an isolated commit (§13). Move to 2.5 when Hilt supports it.
