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
- **Default branch:** `master`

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
- Errors cross layer boundaries as `AppResult<T>` (`core/common/result`), never as raw exceptions into the UI. Wrap throwing calls with `appResultOf { }`, which always rethrows `CancellationException`. Add a new `AppError` case only when the UI must handle it differently.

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
│   └── di/                         // CoroutinesModule (dispatchers + application scope)
├── domain/
│   ├── model/                      // Track, Artist, Album, Playlist, ProviderRef, QueueItem, ...
│   ├── repository/                 // interfaces: CatalogRepository, LibraryRepository, ...
│   └── usecase/                    // only non-trivial/shared logic
├── data/
│   ├── local/
│   │   ├── db/                     // OpenTuneDatabase, migrations, converters
│   │   ├── dao/
│   │   └── entity/
│   ├── remote/                     // HTTP client setup, shared network utilities
│   ├── preferences/                // DataStore-backed settings
│   ├── mapper/
│   ├── repository/                 // repository implementations
│   └── di/
├── provider/
│   ├── api/                        // CatalogProvider, PlaybackProvider, LyricsProvider, capabilities
│   ├── registry/                   // ProviderRegistry
│   ├── resolver/                   // PlaybackResolver (+ stream cache)
│   ├── local/                      // on-device files via MediaStore (first provider)
│   ├── <authorized-source>/        // one package per approved provider
│   └── di/                         // multibinding of providers into the registry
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
Each feature package normally holds `XScreen.kt`, `XViewModel.kt` and `XUiState.kt`, with sub-composables split into separate files as they grow.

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

---

## 5. Networking

- **Choice: Ktor Client** (OkHttp engine) + **kotlinx.serialization**. *(Approved 2026-12-08.)*
  - Reasons: each provider talks to a different API with its own base URL and auth, which per-provider Ktor clients and plugins handle cleanly. Ktor is coroutine-native, uses no reflection, and keeps the domain and network code ready for Kotlin Multiplatform. The OkHttp engine shares its connection pool and cache with Coil and Media3 (`OkHttpDataSource`).
  - Retrofit is not used. Do not mix HTTP client libraries.
- **No API keys in source control.** Keys come from `local.properties` or environment variables and are exposed through `BuildConfig` fields. Every provider must work, or degrade cleanly, when its key is missing.

---

## 6. Dependency injection

- **Hilt** with **KSP** (no kapt).
- `@HiltAndroidApp` on `OpenTuneApplication`, `@AndroidEntryPoint` on `MainActivity` and `OpenTunePlaybackService`, and `@HiltViewModel` for ViewModels.
- Bind interfaces with `@Binds` in `abstract` modules. Use `@Provides` only for third-party objects.
- Providers are registered through **multibinding** (`@IntoSet`), so adding a provider never means editing the registry.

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

```kotlin
// provider/api: illustrative contracts, not final code
interface CatalogProvider {
    val id: ProviderId
    val capabilities: Set<CatalogCapability>          // SEARCH, ARTIST, ALBUM, HOME_FEED, ...
    suspend fun search(query: String, filter: SearchFilter): AppResult<SearchPage>
    suspend fun track(ref: ProviderRef): AppResult<Track>
    suspend fun artist(ref: ProviderRef): AppResult<ArtistDetail>
}

interface PlaybackProvider {
    val id: ProviderId
    fun canPlay(track: Track): Boolean
    suspend fun resolve(track: Track, quality: AudioQuality): AppResult<StreamInfo>
}                                                      // StreamInfo: uri, headers, mimeType, expiresAt

interface LyricsProvider { /* later phase */ }
```

- **`ProviderRef(providerId, externalId)`:** every catalogue entity carries the refs that identify it at its source(s). Domain `Track` has an internal stable id plus `sources: List<ProviderRef>`. Cross-provider matching (ISRC, MusicBrainz IDs) comes later.
- **`ProviderRegistry`:** holds every injected provider (Hilt `Set<...>`), filters by user-enabled state (DataStore) and capability, and orders them by priority.
- **`PlaybackResolver`:** given a `Track`, picks the first enabled `PlaybackProvider` that `canPlay` it and resolves a `StreamInfo`. It caches results until `expiresAt` and falls back to the next provider on failure. It is pure Kotlin and unit-tested.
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
3. Domain models: `Track`, `Artist`, `Album` (minimal), `ProviderRef`, `QueueItem`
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
2. **Catalogue:** Room database (schema export, first real entities) and DataStore, domain models, provider contracts, registry, the local (MediaStore) catalogue provider, catalogue repository, search logic. Tests for the registry and mapping.
3. **Playback:** PlaybackService, ExoPlayer setup, PlaybackController, PlaybackResolver, queue model, queue and state persistence and restore. Tests for the resolver and queue logic.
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
- **Formatting:** official Kotlin style (`kotlin.code.style=official`). Adding ktlint or detekt is a Phase 1 decision.
- Before reporting work as done, run `./gradlew assembleDebug testDebugUnitTest lint` (Windows: `gradlew.bat ...`) and report the real result. Run `assembleRelease` too when a change could affect R8 (reflection, serialization, DI). Run `connectedDebugAndroidTest` when UI or navigation changes and a device or emulator is connected.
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

## 13. Build baseline (updated 2026-12-08, end of Phase 1 on `feature/foundation`)

| Item | Value | Notes |
|---|---|---|
| Gradle wrapper | 9.6.0 | |
| AGP | 9.5.3 | Uses AGP 9 built-in Kotlin, so no `kotlin-android` plugin |
| Kotlin (compose + serialization plugins) | **2.4.21** | Upgraded from 2.2.10 in Phase 2. **Don't go to 2.5.x yet:** Hilt/Dagger 2.61 (newest) reads Kotlin metadata only up to 2.4.0 and fails with "Provided Metadata instance has version 2.5.0". Retry once a Hilt release supports 2.5 |
| KSP | 2.3.15 | Used by Hilt now, and by Room later |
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
| R8 | `optimization { enable = true }` for release | `assembleRelease` passes with no extra keep rules |
| Manifest | `android:name=".OpenTuneApplication"`. No permissions or service yet. `allowBackup=true` | Playback permissions and the service arrive in Phase 3. The backup policy is an open decision |
| Tests | 7 unit tests and 4 instrumented tests, all passing (Pixel 5 AVD, Android 16) | |
| Lint | 0 errors, 12 warnings | The remaining warnings come from the template (unused template colors, a redundant activity label, `mipmap-anydpi-v26` now unnecessary with minSdk 26) or are newer-version notices |

### Dependency plan (added through the version catalog in the phase that first needs each one)
| Purpose | Artifacts | Phase |
|---|---|---|
| Annotation processing | KSP Gradle plugin | 1 ✅ |
| DI | `hilt-android`, `hilt-compiler` (KSP), Hilt Gradle plugin | 1 ✅ |
| DI + navigation | `androidx.hilt:hilt-navigation-compose` | with the first `@HiltViewModel` (2/4) |
| Lifecycle / Compose | `lifecycle-viewmodel-compose`, `lifecycle-runtime-compose` | with the first ViewModel (2/4) |
| Navigation | `navigation-compose` + `kotlinx-serialization` plugin | 1 ✅ |
| Serialization runtime | `kotlinx-serialization-json` | 2 (Ktor). Navigation pulls in `-core` transitively |
| Coroutines | `kotlinx-coroutines-android` | 1 ✅ |
| Coroutine/Flow testing | `kotlinx-coroutines-test`, `turbine` | with the first suspending or Flow logic under test (2) |
| Database | `room-runtime`, `room-ktx`, `room-compiler` (KSP), Room Gradle plugin (schema dir); test: `room-testing` | 2 (moved from 1) |
| Settings | `datastore-preferences` | 2 (moved from 1) |
| Networking | `ktor-client-core`, `-okhttp`, `-content-negotiation`, `-serialization-kotlinx-json`, `-logging` (debug) | 2 |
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

### Open (need maintainer approval)
5. The first remote provider(s) after on-device files, chosen from the candidate list in §8.
6. Testing stack: JUnit 4 (current template) or a move to JUnit 5. Also whether to allow a mocking library.
7. Static analysis: ktlint and/or detekt, and a CI provider (GitHub Actions assumed).
8. Open-source licence (e.g. GPL-3.0 or Apache-2.0). No `LICENSE` file exists yet.
9. `allowBackup` policy for user data (library and favourites).
10. Move `compileSdk` to 37.1 (needs SDK Platform 37.1 installed) to unlock Compose BOM 2026.11+ (Compose 1.13). Until then the BOM stays pinned at 2026.09.00.
11. ~~Upgrade Kotlin to 2.5.x.~~ **Resolved:** 2.5.0 is blocked by Hilt 2.61. Upgraded to **2.4.21** instead, as an isolated commit (§13). Move to 2.5 when Hilt supports it.
