# OpenTune: Project Guide

This file is the source of truth for how OpenTune is built. Read it before writing or changing code. If a change would go against it, stop and ask the maintainer first. Update this file in the same change when an approved decision changes it.

---

## 1. Project identity

- **Name:** OpenTune, an open-source Android music streaming app built for the long term.
- **Platform:** Android first. Kotlin only (no new Java sources).
- **UI:** Jetpack Compose with Material 3. No XML layouts, apart from the manifest, resources and themes the platform needs.
- **Package / applicationId:** `com.opentune.app`
- **Display name:** users see the app as **Melofy** (`app_name` in `res/values/strings.xml`). The project, package, classes, themes and Gradle identifiers stay **OpenTune**. Don't rename them without approval. Text users see must use `@string/app_name`, never a hard-coded name.
- **Repository:** GitHub `biswassuman2023-ctrl/Melofy` (`origin`)
- **Default branch:** `master` (intended). The GitHub remote currently has no `master`: its default is `feature/foundation`. Changing that is deferred until the maintainer decides.

### Principles
1. **Legal and authorized sources only.** OpenTune never scrapes, circumvents DRM, uses private or undocumented APIs, or bypasses another service's terms. Every music source must have documented, permitted access (see §8).
2. **Maintainability over speed.** Small, well-named units with clear boundaries.
3. **Offline-friendly.** The local library, favourites, queue and playback state survive process death and work without a network connection.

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
| `playback` | MediaSessionService, player wiring, queue persistence | `domain`, `data` | `ui` (except the session activity intent) |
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
│   ├── resolver/                   // PlaybackResolver (+ stream cache), Phase 3
│   ├── local/                      // on-device files via MediaStore, Phase 3
│   ├── <authorized-source>/        // one package per approved provider
│   └── di/                         // ✅ ProviderModule (@Multibinds Set<CatalogProvider>)
├── playback/
│   ├── service/                    // OpenTunePlaybackService : MediaSessionService
│   ├── player/                     // ExoPlayer construction, audio attributes, data sources
│   ├── controller/                 // PlaybackController: UI-facing API over MediaController
│   ├── queue/                      // queue model ops + persistence
│   ├── state/                      // PlaybackState snapshot, save/restore
│   └── di/
└── ui/
    ├── OpenTuneApp.kt              // root composable: Scaffold + bottom bar + NavHost
    ├── theme/                      // existing Color/Theme/Type
    ├── navigation/                 // Routes.kt (@Serializable), TopLevelDestination, OpenTuneNavHost, OpenTuneBottomBar
    ├── components/                 // shared composables: PlaceholderContent, later TrackRow, Artwork, ...
    └── feature/
        ├── home/                   // HomeScreen + HomeViewModel + HomeUiState
        ├── search/
        ├── artist/
        ├── library/                // favourites + local library
        ├── player/                 // MiniPlayer
        └── nowplaying/             // NowPlayingScreen + queue sheet
```
Each feature package normally holds `XScreen.kt`, `XViewModel.kt` and `XUiState.kt`, with sub-composables split into separate files as they grow. ✅ marks packages that have code (end of Phase 2); the rest are planned.

---

## 3. Playback

- **Engine:** AndroidX Media3 `ExoPlayer`.
- **Background playback:** `OpenTunePlaybackService : MediaSessionService`. The service owns the single `ExoPlayer` and `MediaSession`. Media3 handles the media notification and foreground-service state (`DefaultMediaNotificationProvider`).
  - Manifest: `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PLAYBACK`, `POST_NOTIFICATIONS` (API 33+), `INTERNET`, and the service declared with `foregroundServiceType="mediaPlayback"` and the `androidx.media3.session.MediaSessionService` intent filter.
  - Upgrading to `MediaLibraryService` (for Android Auto and other browsing clients) is a later, separate decision.
- **UI ↔ player:** the UI never touches `ExoPlayer` directly. `PlaybackController` wraps a `MediaController` connected through a `SessionToken`, and it exposes:
  - `StateFlow<PlayerUiState>` (current item, isPlaying, position, duration, repeat/shuffle, queue)
  - commands: `play(tracks, startIndex)`, `playNext`, `addToQueue`, `move`, `remove`, `seekTo`, `skip*`, `toggleShuffle`, `cycleRepeat`.
- **Late stream resolution:** queue items store a **track reference**, not a stream URL. URLs are resolved at play time through `PlaybackResolver`, using `MediaSession.Callback.onAddMediaItems`, a `ResolvingDataSource`, or both. This handles expiring URLs.
- **Persistent queue and state:** queue items, the current index, position, shuffle and repeat mode are stored in Room (`queue_item` and `playback_state` tables). They are saved on change (position saves are debounced and also written on pause and stop) and restored when the service starts, so restoring doesn't depend on the UI. Playback resumption uses `MediaSession.Callback.onPlaybackResumption`.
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
- Nothing injects the client yet, and the manifest has **no `INTERNET` permission**. Both arrive with the first approved remote provider. Provider DTOs stay inside that provider's package.

---

## 6. Dependency injection

- **Hilt** with **KSP** (no kapt).
- `@HiltAndroidApp` on `OpenTuneApplication`, `@AndroidEntryPoint` on `MainActivity` and `OpenTunePlaybackService`, and `@HiltViewModel` for ViewModels.
- Bind interfaces with `@Binds` in `abstract` modules. Use `@Provides` only for third-party objects.
- Providers are registered through **multibinding** (`@IntoSet`), so adding a provider never means editing the registry. `ProviderModule` declares `@Multibinds Set<CatalogProvider>`, so the set is legal while it is still empty.
- Current modules: `CoroutinesModule`, `TimeModule` (`core/di`); `DatabaseModule`, `DataStoreModule`, `NetworkModule` (`@Provides`, third-party objects) and `RepositoryModule` (`@Binds` for the four repository interfaces) in `data/di`; `ProviderModule` in `provider/di`. Repositories, the registry and DAOs are singletons.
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

### 8.4 Playback contracts (Phase 3, not implemented)
```kotlin
interface PlaybackProvider {
    val id: ProviderId
    fun canPlay(song: Song): Boolean
    suspend fun resolve(song: Song, quality: AudioQuality): AppResult<StreamInfo>
}                                                      // StreamInfo: uri, headers, mimeType, expiresAt

interface LyricsProvider { /* later phase */ }
```
- Catalogue metadata access **never** implies permission to play. Playback contracts stay in their own interfaces and packages, and the catalogue code has no playback dependency.
- **`PlaybackResolver`:** given a `Song`, picks the first enabled `PlaybackProvider` that `canPlay` it and resolves a `StreamInfo`. It caches results until `expiresAt` and falls back to the next provider on failure. It is pure Kotlin and unit-tested.
- Each provider is self-contained in its own package: client, DTOs, mappers and a Hilt module. Providers never import each other.

### Authorized-source policy (mandatory)
A provider may be added **only** if:
1. The source offers a public, documented API or the content is the user's own (on-device files).
2. Its terms allow third-party client use, including streaming playback where applicable.
3. Its licensing and attribution requirements are met in the UI.
4. The maintainer has approved it.

Not allowed under any circumstances: scraping, reverse-engineered or private APIs, DRM circumvention, using a commercial service's content outside what its terms permit, and bundling copyrighted audio.

Candidate sources (each needs approval and a check of its terms before integration): **on-device files (MediaStore)**, Jamendo API (Creative Commons music, client ID), Internet Archive audio collections, Radio Browser (internet radio), MusicBrainz + Cover Art Archive (metadata and art only), LRCLIB (lyrics only).

---

## 9. MVP scope

1. Home screen (sections fed by catalogue providers and the local library)
2. Search (tracks and artists, debounced, provider-aware)
3. Domain models: `Song`, `Artist`, `Album` (minimal), `ProviderRef`, `QueueItem`
4. Provider abstraction: contracts, registry and resolver, with **on-device files** as the first provider
5. Playback: MediaSessionService + ExoPlayer, background playback and a notification
6. Queue: play now, play next, add, reorder, remove, shuffle, repeat
7. Mini-player
8. Now Playing screen (artwork, seek bar, controls, queue access)
9. Favourites
10. Local library (on-device music and saved items)

Out of MVP: lyrics, downloads/offline caching of remote streams, playlists editing beyond basics, Android Auto, Chromecast, equalizer, accounts or sync.

---

## 10. Development phases

Each phase ends with a green build, passing tests, and a review with the maintainer.

1. **Foundation:** dependency and toolchain updates (approved list), Hilt app wiring, package skeleton, dispatchers and result types, navigation shell, CI (build + unit tests + lint, pending decision 7).
   *Implemented on `feature/foundation` (2026-12-08), except CI:* Hilt wiring, `core/common` (dispatchers, scope, `AppResult`), the navigation shell (Home/Search/Library tabs with placeholder screens, previews and an instrumented navigation test). The Room database and DataStore were moved to Phase 2: Room can't compile a database with no entities, and a placeholder table would only be removed later.
2. **Catalogue:** Room database (schema export, first real entities) and DataStore, domain models, provider contracts, registry, catalogue repository, search logic, shared HTTP client. Tests for the registry and mapping.
   *Implemented on `feature/catalogue` (2026-12-08), awaiting review:* order 2C (domain models, song identity) → 2D (contracts, registry, DataStore settings) → 2E (catalogue repository) → 2A (Room: `song_identity`, `search_history`, schema export, migration tests) → 2B (Ktor client, `safeApiCall`) → 2F (this document). No real provider is registered, and no playback or UI code was added. The on-device (MediaStore) provider moved to Phase 3.
3. **Playback:** the on-device (MediaStore) provider (moved from Phase 2), PlaybackService, ExoPlayer setup, PlaybackController, PlaybackResolver, queue model, queue and state persistence and restore. Tests for the resolver and queue logic.
4. **UI:** Home, Search, Artist, Library, MiniPlayer, Now Playing, queue sheet.
5. **Persistence:** favourites, local library, recently played, settings, migration tests.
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
  - Shared JVM fakes live in `app/src/test/.../testing/`: `FakeCatalogProvider`, `FakeSuggestingCatalogProvider`, `InMemoryProviderSettingsRepository`, `InMemorySongIdentityRepository`, `CatalogFixtures`. Reuse them before writing new ones.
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

## 13. Build baseline (updated 2026-12-08, end of Phase 2 on `feature/catalogue`)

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
| R8 | `optimization { enable = true }` for release | `assembleRelease` passes with no extra keep rules (release APK 3.2 MB) |
| Manifest | `android:name=".OpenTuneApplication"`. No permissions or service yet. `allowBackup=true` | `INTERNET` arrives with the first approved remote provider; playback permissions and the service in Phase 3. The backup policy is an open decision |
| Tests | 48 unit tests and 16 instrumented tests, all passing (Pixel 5 AVD, Android 16) | Unit: AppResult 6, DomainModel 6, ProviderRegistry 9, DefaultCatalogRepository 12, DataStore settings 4, SafeApiCall 10, template 1. Instrumented: navigation 3, song identity 5, search history 5, migrations 2, template 1 |
| Lint | 0 errors, 12 warnings | The remaining warnings come from the template (unused template colors, a redundant activity label, `mipmap-anydpi-v26` now unnecessary with minSdk 26) or are newer-version notices |

### Dependency plan (added through the version catalog in the phase that first needs each one)
| Purpose | Artifacts | Phase |
|---|---|---|
| Annotation processing | KSP Gradle plugin | 1 ✅ |
| DI | `hilt-android`, `hilt-compiler` (KSP), Hilt Gradle plugin | 1 ✅ |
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
| Playback | `media3-exoplayer`, `media3-session`, `media3-datasource-okhttp`, optional `media3-ui-compose` | 3 |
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
- **On-device (MediaStore) provider moved to Phase 3.** Phase 2 registers no real provider.
- **Shared Ktor client and `safeApiCall`** with no new `AppError` cases (§5.1).
- **Phase order:** 2C → 2D → 2E → 2A → 2B → 2F.
- **Default-branch change deferred** (§1).

### Open (need maintainer approval)
5. The first remote provider(s) after on-device files, chosen from the candidate list in §8. No provider is chosen silently. Adding one also adds the `INTERNET` permission.
6. Testing stack: JUnit 4 (current template) or a move to JUnit 5. Also whether to allow a mocking library.
7. Static analysis: ktlint and/or detekt, and a CI provider (GitHub Actions assumed).
8. Open-source licence (e.g. GPL-3.0 or Apache-2.0). No `LICENSE` file exists yet.
9. `allowBackup` policy for user data (library and favourites).
10. Move `compileSdk` to 37.1 (needs SDK Platform 37.1 installed) to unlock Compose BOM 2026.11+ (Compose 1.13). Until then the BOM stays pinned at 2026.09.00.
11. ~~Upgrade Kotlin to 2.5.x.~~ **Resolved:** 2.5.0 is blocked by Hilt 2.61. Upgraded to **2.4.21** instead, as an isolated commit (§13). Move to 2.5 when Hilt supports it.
