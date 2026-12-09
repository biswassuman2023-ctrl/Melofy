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
| `playback` | MediaSessionService, player wiring, queue persistence | `domain`, `data`, `provider` (`PlaybackResolver` and its `StreamRequest` only) | `ui` (except the session activity intent) |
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
│   │   ├── dispatcher/             // @IoDispatcher, @DefaultDispatcher, @MainDispatcher (3F), @ApplicationScope qualifiers
│   │   └── result/                 // AppResult, AppError, appResultOf { }
│   └── di/                         // CoroutinesModule (dispatchers + application scope), TimeModule (Clock)
├── domain/
│   ├── model/                      // ✅ ProviderRef/ProviderId, Song/SongId, Artist, Album, Playlist, Artwork,
│   │                               //    SearchType/SearchResults, CatalogSearch/CatalogStatus, ProviderInfo/Health/Setting,
│   │                               //    SavedQueue/SavedQueueEntry/SavedPlaybackState/SavedRepeatMode (3G)
│   ├── repository/                 // ✅ CatalogRepository, SongIdentityRepository, SearchHistoryRepository,
│   │                               //    ProviderSettingsRepository, PlaybackQueueRepository (3G) (later: LibraryRepository, ...)
│   └── usecase/                    // only non-trivial/shared logic (none yet)
├── data/
│   ├── local/
│   │   ├── db/                     // ✅ OpenTuneDatabase, OpenTuneMigrations
│   │   ├── dao/                    // ✅ SongIdentityDao, SearchHistoryDao, SongMatchDao (3E.3), PlaybackQueueDao (3G)
│   │   └── entity/                 // ✅ SongIdentityEntity, SearchHistoryEntity, SongMatchEntity (3E.3),
│   │                               //    QueueItemEntity, PlaybackStateEntity (3G)
│   ├── remote/                     // ✅ createHttpClient, networkJson, NetworkTimeouts, safeApiCall
│   ├── preferences/                // ✅ DataStoreProviderSettingsRepository
│   ├── mapper/                     // (none yet)
│   ├── repository/                 // ✅ DefaultCatalogRepository, RoomSongIdentityRepository, RoomSearchHistoryRepository
│   └── di/                         // ✅ DatabaseModule, DataStoreModule, NetworkModule, RepositoryModule
├── provider/
│   ├── api/                        // ✅ CatalogProvider, SearchSuggestionsCapability, CatalogSearchPage, CatalogSong
│   │                               //    (later: PlaybackProvider, LyricsProvider)
│   ├── registry/                   // ✅ ProviderRegistry
│   ├── resolver/                   // ✅ PlaybackResolver, StreamCache (3A); ✅ matching/ (3E.1: TrackMatcher, TitleParser,
│   │                               //    TextNormalizer, MatchConfig, TrackDescriptor); ✅ StreamRequest (3E.2); ✅ 3E.4: SourceAttempts,
│   │                               //    MatchFallback, CatalogMatchFallback, AlternativeSourceFinder, FallbackConfig, NoMatchCache, SongLocks
│   ├── youtube/                    // Phase 3D: InnerTubeX adapter. ✅ 3D.3 catalogue: YouTubeCatalogProvider, YouTubeSearchMapper,
│   │                               //    createYouTubeHttpClient, youTubeApiCall, YouTubeProvider (id). ✅ 3D.4 playback: YouTubePlaybackProvider,
│   │                               //    YouTubeStreamExtractor (InnerTubeStreamExtractor), checkYouTubeHealth. ✅ 3D.6: YouTubeModule
│   │                               //    (registration, @YouTubeHttpClient). InnerTubeX types stay here
│   ├── audius/ jamendo/ internetarchive/   // Phase 3E: official-API adapters, each pending approval (§8.6)
│   └── di/                         // ✅ ProviderModule (@Multibinds Set<CatalogProvider> and Set<PlaybackProvider>)
├── playback/                       // Phase 3 (3B: source/, player/, di/; 3C: session/, service/; 3F: controller/, player/ recovery)
│   ├── source/                     // ✅ SongUri, SongStreamDataSource (+ Factory), StreamLoadErrorPolicy, stream exceptions
│   ├── player/                     // ✅ PlayerFactory (ExoPlayer + audio attributes + network wake mode), Song.toMediaItem();
│   │                               //    3F: FailedItemRecovery, ConsecutiveFailures, PlaybackProblems (classification), ShuffleOrderKeeper, ShuffleOrders
│   ├── session/                    // ✅ OpenTuneSessionCallback, ControllerAccessPolicy, QueueEdit, QueueEditCommands, QueueEditor (id-based edits, §3.3)
│   ├── service/                    // ✅ OpenTunePlaybackService : MediaSessionService, PlaybackServiceEvents (+ lastProblem, 3F)
│   ├── controller/                 // ✅ 3F: PlaybackController (interface), MediaPlaybackController, ControllerConnection,
│   │                               //    PlaybackState, PlayerSnapshot, QueueCommands, FutureAwait (ListenableFuture.await)
│   ├── state/                      // ✅ 3G: QueuePersistence (SessionQueueGate), QueueRestorer, SavedQueueValidator,
│   │                               //    QueueSnapshots, QueuePersister, QueueSaveScheduler, SavedQueueItems (§3.4)
│   └── di/                         // ✅ PlaybackModule (@StreamUpstream DefaultHttpDataSource.Factory, @ForegroundServiceTimeout),
│                                   //    PlaybackControllerModule (@Binds PlaybackController, 3F)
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

*Status: 3B (engine), 3C (background service, session, notification) and 3D (YouTube provider, §8.7) implemented. Engine and service tests use synthetic providers and generated audio; real YouTube songs were played through the production player only in the hand-run 3D.7 measurement on the emulator (§8.7). 3F (queue and `PlaybackController`, §3.3) is implemented and tested on the emulators with synthetic songs; nothing in the running app calls the controller until the Phase 4 UI, so the running app still starts no playback. 3G (queue persistence and playback resumption, §3.4) is implemented and tested on the emulators with synthetic songs. 3H (final verification, §3.5) ran on the emulators only; physical-device checks are pending.*

### 3.1 Engine (implemented in Phase 3B, `playback/source`, `playback/player`)
- **`SongUri`** (pure Kotlin): `opentune://song/<songId>?ref=<providerId>/<externalId>&ref=...`, plus optional match metadata since 3E.2 (§8.5). Ids are percent-encoded and ref order is kept. `parse` returns null for anything malformed. `Song.toMediaItem()` sets `mediaId` to the `SongId`, uses `SongUri.of(id, refs, matchMetadata())`, and adds display metadata. It never holds a stream URL.
- **`SongStreamDataSource`** is a custom `DataSource`, used as `DefaultMediaSourceFactory`'s data source factory.
  - `open` parses the `SongUri` and calls `PlaybackResolver.resolve(songUri.toStreamRequest(), AudioQuality.HIGH)` (the refs and match metadata; 3E.2) with `runBlocking` on the player's loading thread. It then opens the upstream with the player's `DataSpec` through `buildUpon()`, which keeps position, length, flags and key. The provider's headers are added and win on clashes.
  - The upstream is `@StreamUpstream DataSource.Factory`, provided by `PlaybackModule` as Media3's `DefaultHttpDataSource` (connect 10 s, read 15 s). No extra HTTP library is used, and Ktor doesn't carry audio bytes.
  - **Refresh:** when the upstream answers HTTP 403, 404 or 410, the resolved ref's cached stream is dropped. The song is then resolved and opened **once** more, possibly from another source: its own refs and saved matches only (`ResolvePurpose.REFRESH`, 3E.4), never a new fallback search. If that also fails, the **original** exception is thrown, with the second one attached as suppressed. There is never more than one refresh per `open`, and other statuses are not refreshed.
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
  - **Warm-up (3D.6; moved to the first Play on 2026-12-09):** providers are warmed up on the user's **first explicit Play** in the service's lifetime, never when the service starts, restores the queue, builds the session or notification, or a controller connects. `FirstPlayWarmUp` (`playback/service`) is a player listener: `playWhenReady` turning true with reason `PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST` (Play from the app, the notification, a headset or Bluetooth, or playback resumption) calls `PlaybackResolver.warmUp()` in a service-owned scope on the `@DefaultDispatcher`, cancelled in `onDestroy`. The Play itself never waits for it: the warm-up runs in parallel with the first song's own resolve, so on the very first Play the two may do the same setup work at the same time (not measured with live YouTube). At most one runs at a time (atomic guard), so Play commands close together start one. Once a warm-up warms up any provider, none runs again in that lifetime. If nothing warmed up (failure, timeout or exception), the next Play tries again, at most `MAX_ATTEMPTS` (3) per lifetime; a failure never affects playback (the first resolve does the setup itself). A service with no warm-up-capable provider calls the resolver at most 3 times, which contacts nothing. Only the ids that warmed up are logged (`OpenTunePlayback`, debug level). Tested: `FirstPlayWarmUpTest` (JVM, 9) and `FirstPlayWarmUpServiceTest` (both AVDs, 5).
  - Notification: `DefaultMediaNotificationProvider` with Melofy's own small icon (`ic_notification`) and channel name (`playback_notification_channel_name`, "Playback"). The session activity opens `MainActivity`.
  - **Foreground timeout:** after a pause Media3 keeps the service in the foreground for `@ForegroundServiceTimeout` ms. Production uses Media3's default (`DEFAULT_FOREGROUND_SERVICE_TIMEOUT_MS`, 10 minutes). Tests replace it with 3 s.
  - **`PlaybackServiceEvents`** (singleton) counts foreground starts that Android refused (`MediaSessionService.Listener.onForegroundServiceStartNotAllowedException`, API 31+). The failure is also logged with the tag `OpenTunePlayback`.
- **Controller access (`ControllerAccessPolicy`, `OpenTuneSessionCallback`):**
  - `FULL` (all default player commands, including adding and replacing items) only for a controller that is not the platform/legacy controller, not the media-notification controller, and has Melofy's own uid **and** a package name that Media3 verified as Melofy's. `isTrusted` is never used.
  - Everyone else, including the notification, Bluetooth, lock screen, system UI and other apps, gets `TRANSPORT_ONLY`: play/pause, prepare, stop, seek within the item, next/previous and reading the current item, metadata and timeline. Custom session commands: none (`FULL` also gets the id-based queue edits, §3.3).
  - `onAddMediaItems` refuses (`SecurityException`) unless the controller has `FULL`, and refuses (`UnsupportedOperationException`) any item whose URI isn't a `SongUri` with the same song id as its `mediaId`. So no controller can make the service play an arbitrary URL.
- **Android 17 background-audio hardening (findings on the API 37 emulator, build CE2A.260420.051.A2):**
  - The working adb command is `cmd audio set-hardening <enable|throw|disable>` / `cmd audio clear-hardening`. The documented `set-enable-hardening` is accepted silently but does nothing.
  - On API 37 `dumpsys audio` prints no `AudioHardening` lines (API 36 does print audit lines).
  - A deliberate violation (background `AudioTrack` with no foreground service) from an **instrumented** process was neither muted nor rejected, in any mode. Instrumentation exempts the app, so automated API 37 runs prove functionality only, not compliance. A non-instrumented check needs a real provider (3D) or an approved debug harness.
  - 3D.7: real YouTube streams played normally under `throw` too (still instrumented, so still exempt). On API 37 `logcat` shows AudioFlinger lines `AfPlaybackCommon: creating track with enforcement level 2 reason NONE shouldHarden 1` for each track. A non-instrumented check is still open: with YouTube registered, nothing in the app can start playback without instrumentation until the controller (3F) or UI (Phase 4) exists.
- **Not in 3C:** the `PlaybackController` (3F, §3.3), queue persistence and playback resumption (3G, §3.4).
- **3F additions to the service:** `onCreate` adds two player listeners before building the session, `FailedItemRecovery` and `ShuffleOrderKeeper` (§3.3), and `onDestroy` releases them before the player. The session callback and `ControllerAccessPolicy` were unchanged in 3F; the callback gained the id-based queue edits later (§3.3).

### 3.3 Queue and controller (implemented in Phase 3F, `playback/controller`, `playback/player`)
*Tested = covered by a JVM or emulator test named in §11/§13. Assumed = reasoned from Media3's documentation or code, not measured.*

- **Queue ownership:** the service's ExoPlayer playlist **is** the queue (order, current item, shuffle, repeat). The controller keeps no copy: every `PlaybackState` is rebuilt from a `MediaController` snapshot (`PlayerSnapshot`), so the notification, Bluetooth and the app always agree (tested: the state equals a raw Media3 controller's view).
- **API (`PlaybackController`, bound to `MediaPlaybackController`, singleton):** `state: StateFlow<PlaybackState>` and suspend commands, each returning `AppResult<Unit>` and never throwing (except cancellation): `play(songs, startIndex)`, `playNow(song)`, `playNext(songs)`, `addToQueue(songs)`, `skipToQueueItem(songId)`, `remove(songId)`, `move(songId, after)`, `clearQueue()`, `playPause()`, `seekTo(Duration)`, `skipToNext()`, `skipToPrevious()`, `setShuffle(enabled)`, `cycleRepeat()`. An empty or badly indexed `play`, a play\/seek on an empty queue, or a service that can't be reached is a `Failure(AppError.Unexpected)` that changes nothing; `skipToQueueItem`, `remove` or `move` naming a song that isn't queued is a `Failure(AppError.NotFound)` (tested).
- **State (`PlaybackState`):** `connection` (`DISCONNECTED`, `CONNECTING`, `CONNECTED`), `queue: List<QueueEntry>` (song id, title, artist line, album, artwork URL, duration) **in playlist order**, even while shuffled; `currentIndex` (null when empty); `status` (`IDLE`, `BUFFERING`, `READY`, `ENDED`); `isPlaying`, `playWhenReady`; `position`, `bufferedPosition`; `duration` (Media3's `C.TIME_UNSET` → the song's metadata duration, else null); `shuffleEnabled`; `repeatMode` (`OFF`, `ONE`, `ALL`); `problem: PlaybackProblem?` (the service's last one). Position is published every 500 ms while playing, and on every Media3 event.
- **Queue rules (D-3F-1, D-3F-6; pure logic in `QueueCommands`, JVM-tested, then measured on the emulator):**
  - A `SongId` is in the queue at most once. `play(list, start)` keeps the first copy of each song and moves the start index to it. `playNow`, `playNext` and `addToQueue` **move** a song already queued instead of copying it; different `SongId`s are always separate entries, even for the same recording.
  - `play` replaces the queue and starts at the chosen song. `playNow(song)` inserts it after the current song and starts it; a song already queued is selected instead. `playNext` puts songs right after the current one (the current song itself is left where it is); `addToQueue` appends (moving queued songs to the end). Neither starts playback, except that adding to an **empty** queue prepares it **paused**.
  - `remove` of another song keeps the current one playing. Removing the current song plays the next one (measured). Removing the current **last** song makes the new last song current and the player `ENDED` (measured Media3 behaviour). `move` keeps the current song playing without reopening its stream (measured). `clearQueue` pauses, empties and stops.
  - Next/previous follow Media3: previous restarts the song after 3 s, otherwise goes to the previous one (measured). At the end of the queue with repeat off the player is `ENDED`, and Play starts the last song again (measured).
- **Queue edits by song id, in the service (2026-12-10):** `playNow`, `playNext`, `addToQueue`, `skipToQueueItem(songId)`, `remove(songId)` and `move(songId, after)` (right after `after` in playlist order, or to the front when it is null). No command takes a queue position any more; only `play(songs, startIndex)` has an index, into its own list.
  - **The service plans and applies each edit on its own playlist.** The app sends a Media3 custom session command (`QueueEditCommands`) carrying ids, or whole song items for adds. `OpenTuneSessionCallback.onCustomCommand` applies it with `applyQueueEdit` (`QueueEditor.kt`; pure planning in `QueueCommands` and `stepFor`, JVM-tested) in one main-thread step. So an out-of-date copy in a controller can't hit another song or copy a queued one (tested with deliberately stale copies). Shuffle order, saving and recovery follow from the player's own events as before.
  - **Failures change nothing:** a named song that isn't queued, or a song moved after itself, is `NotFound`. A song already in place, or an empty add, is a success.
  - **Order:** Media3 runs custom commands at once but batches a controller's player commands until its next main-thread message (checked in its 1.11.1 bytecode), so an edit waits for the start-up restore (`SessionQueueGate.restored`) and then one message: a `play(songs)` sent just before it is applied first. In the app, queue commands run one at a time in call order (a mutex); transport, shuffle and repeat don't wait. An edit with no answer after 10 s fails, so it can't block later ones.
  - **What the app shows:** the service answers one main-thread message after the edit, when Media3 has already sent the new playlist, so `PlaybackState` shows the result when the command returns. This also fixed the wrong current song shown for a moment after `playNext` or `addToQueue`: Media3 1.11.1's controller estimates the current index one too high when an earlier song moves exactly onto it, and Melofy no longer edits through that estimate (tested: the shown current song never changes during such edits).
  - **Access:** only `FULL` controllers get these commands; the callback checks again and also checks added items as `onAddMediaItems` does (tested).
  - **Limits:** the controller and service share one process, so long lists aren't bound by the binder's size (1,500 songs tested); moving the service to its own process would need chunked adds.
- **Shuffle and repeat (D-3F-4):** turning shuffle on makes the current song first in the shuffled order and randomises the rest; turning it off returns to playlist order with the same current song (measured). `ShuffleOrderKeeper` in the service does this with `ExoPlayer.setShuffleOrder` (`@UnstableApi`, so it can't live in the controller). It tracks the shuffled order **by song id** and rebuilds it after every playlist change, because Media3 alone does not keep it (measured on the emulator): on a move Media3 keeps the order's *indices*, which reshuffles the songs themselves, and it inserts added songs at random places, also among the songs already played in this pass. So while shuffled: moved and removed songs leave the rest in their shuffled order; added songs (Play next, Add to queue) get random places **after** the current song; a new current song after a playlist change (Play Now, replace, removal of the current song) is moved to the front (measured; pure logic in `ShuffleOrders`, JVM-tested). Repeat cycles `OFF → ALL → ONE → OFF` (measured: ONE repeats the song, ALL wraps around). **Assumed, not measured:** `skipToQueueItem` while shuffled follows the existing shuffled order from that song, and replacing the queue with an identical current `MediaItem` may not trigger the move to the front.
- **Failure classification (`PlaybackProblems`, JVM-tested):** each player error becomes a `PlaybackProblem(songId, kind, failure, stoppedPlayback, errorCode)` with a `PlaybackProblemKind`:
  - `SONG_UNAVAILABLE` (song-level): a `StreamUnavailableException` whose `PlaybackFailure` is `NoPlayableSource`, or `AllSourcesFailed` / `NoConfidentMatch` / `FallbackTimedOut` unless **every** attempt was a network failure or timeout; HTTP 403/404/410 after the one refresh; `InvalidSongUriException`; Media3 codes `IO_FILE_NOT_FOUND`, `IO_BAD_HTTP_STATUS`, `IO_CLEARTEXT_NOT_PERMITTED`, `IO_READ_POSITION_OUT_OF_RANGE`, `IO_NO_PERMISSION`.
  - `UNSUPPORTED_FORMAT` (song-level): `IO_INVALID_HTTP_CONTENT_TYPE`, `PARSING_*`, `DECODER_*`, `DECODING_*`.
  - `NETWORK`: resolver failures where every attempt was `Network` or timed out; other HTTP statuses; `IO_NETWORK_CONNECTION_FAILED`, `IO_NETWORK_CONNECTION_TIMEOUT`, `TIMEOUT`.
  - `UNKNOWN`: every other code. Handled like `NETWORK` (stop, don't skip), so an unexpected error never skips through the queue.
- **Recovery (D-3F-2, `FailedItemRecovery`, a listener on the service's player, so it works with no UI connected; tested):** a song-level failure is reported and the player moves to the next song and prepares it; a `NETWORK` or `UNKNOWN` failure stops on that song (the player stays `IDLE` with its error) and Play (or next/previous) prepares it again. `ConsecutiveFailures` stops after **3** consecutive song-level failures, or when the failing song is the last (`hasNextMediaItem`, which ignores repeat ONE, so repeat ONE never loops on a failing song and a failing last song never wraps). The count resets when a song reaches `READY` and after the stop at 3 failures (a manual retry starts fresh); a `NETWORK` or `UNKNOWN` failure neither counts nor resets it. Each error is handled once (an identity guard plus a check that it is still the player's current error). Logs (`OpenTunePlayback`, warning) carry the song id, kind and code, never a URL.
- **Problem reporting:** the service reports through the process-wide `PlaybackServiceEvents.lastProblem` (`StateFlow<PlaybackProblem?>`, each with a rising `occurrence` number), because a `PlaybackException` sent to a `MediaController` loses its cause. A problem that stopped playback is cleared when a song next reaches `READY`; one that was skipped stays until the next. The controller copies it into `PlaybackState.problem`.
- **Connection lifecycle:** (fixed 2026-12-10: a cancelled connection attempt can no longer clear a newer one.) `ControllerConnection` builds one `MediaController` (`SessionToken` of `OpenTunePlaybackService`) on the main thread; concurrent callers share one attempt. It connects when `state` gets its first collector or a command runs, and is released **5 s** after the last collector stops and no command runs (tested). A disconnect from the service (e.g. it stopped) sets `DISCONNECTED`; it does **not** reconnect by itself, because that would start the service again. The next command or a new collector connects again (tested). Media3 calls run on the main thread through `@MainDispatcher` (`Dispatchers.Main.immediate`); `ListenableFuture`s are awaited with the hand-written `FutureAwait` (no `kotlinx-coroutines-guava`).
- **External controllers (D-3F-3, unchanged from §3.2):** the notification, lock screen, Bluetooth, headset buttons and other apps get `TRANSPORT_ONLY`: play/pause, seek within the song, next/previous and reading the timeline and metadata. They cannot add, remove, move, replace or clear items, change shuffle or repeat, or jump to a queue item (tested: `TransportCommandsTest`; platform `cmd media_session dispatch` and headset key events move through the queue).
- **Not verified (manual checks, pending the maintainer):** lock-screen and notification buttons pressed by hand, Bluetooth and wired headsets, a real network drop, physical phones, and Android 17 background-audio compliance outside instrumentation (§3.2).
- **Seen once each and not reproduced (open):** during 3F verification a song stayed `BUFFERING` at position 0 with no duration for 15 s twice (once in `playNowInserts…` on the Android 16 AVD, before the test teardown was fixed, once in `repeatAllWraps…` with 1 s tones on the Android 16 AVD), and one `input keyevent KEYCODE_MEDIA_NEXT` did not reach the session on the Android 17 AVD. Neither came back in 26 later repeated runs of the controller tests on both AVDs or in the final full run. `QueueRig` now logs every thread's stack (tag `QueueRig`) when a wait times out, to show where such a load is stuck next time. In 3G verification a third one-off appeared on the Android 16 AVD: in `queueChangesWhileShuffledKeepTheCurrentSong` the **immediate** check `assertTrue(rig.state.isPlaying)` (line 124), right after four asynchronous queue edits, found the controller's state not playing. It was **not** a shuffle-order failure (the 3G report first described it wrongly as "current song not first after adds"; the shuffle-order check is a separate, later assertion). Not reproduced in 16 later runs (§13); see §3.5 for the 3H investigation. A fourth one-off, in the first-Play warm-up regression on the Android 16 AVD (2026-12-09): `ExternalControlsAndLifecycleTest.theConnectionIsReleasedFiveSecondsAfterTheLastCollectorStops` found the controller still connected 8.5 s after its last collector stopped (release is due after 5 s); not reproduced in 8 reruns; open (§13). Two one-offs on 2026-12-10 were traced in the device log to the emulator, not Melofy: a `KEYCODE_MEDIA_NEXT` on the Android 17 AVD that Android dropped ("Dropping KEY event because there is no focused window"; probably also the cause of the earlier one above), and a song on the Android 16 AVD stopped by `com.android.systemui` sending Stop to the session while the emulator was still starting.

### 3.4 Queue persistence and resumption (implemented in Phase 3G, `playback/state`; decisions in §14)
- **What is saved** (Room v3, §4.2; `PlaybackQueueRepository` → `RoomPlaybackQueueRepository`): per queue item its playlist position, `SongId`, the item's `SongUri` exactly as the player holds it (refs and match metadata, **never a stream URL**), title, artist line, album, artwork URL, duration and its rank in the shuffled order; and one state row (id 0, enforced in the DAO): format version (`SavedPlaybackState.FORMAT_VERSION` = 1), queue length, current index and song id, position, shuffle on/off, repeat mode as the text `OFF` / `ONE` / `ALL`, and the time saved. Never saved: a `PlaybackProblem`, the failure count, `playWhenReady`, buffered position or any stream.
- **Capture** (`Player.captureQueue()` → `QueueSnapshots.of`, pure, JVM-tested) runs on the player's thread; shuffle ranks are recorded only while shuffle is on and the shuffled order covers every item.
- **When it saves** (`QueuePersister`, a listener on the service's player, so it works with no UI): playlist changes, current-item changes, shuffle on/off and shuffle-order changes (which arrive as playlist timeline changes), repeat changes, pause, `ENDED`, `IDLE` (stop), player errors and seeks. While playing, a timer asks for a save every **10 s**; it stops when playback stops for any reason. There is no save every 500 ms.
- **How it writes** (`QueueSaveScheduler`, JVM-tested): requests are conflated into one writer, which waits **500 ms** after a request, captures the newest state and writes it on `@IoDispatcher`; one write at a time, never cancelled half way. When the songs are the same as the last successful write, only the state row is written; otherwise items and state are replaced in **one transaction** (a failed write leaves the previous save intact; tested). A failed write is logged (exception class only) and the next one writes everything.
- **Final save:** `onDestroy` captures the state **before** the player is released and writes it in the `@ApplicationScope`, so the main thread never waits for the disk.
- **Start-up restore** (`QueuePersistence.start`, once per service): the save is loaded and checked (`SavedQueueValidator`, pure, never throws, JVM-tested) and, if the player is still empty, put into it with `setMediaItems(items, start, position)`, then the saved shuffle order (`ShuffleOrderKeeper.restore`), then shuffle mode, then repeat mode. It **never** calls `prepare()` or `play()`: the player stays `IDLE`, paused, nothing is resolved and no provider or stream is contacted (no warm-up either: it waits for the first Play, §3.2), and the service does not go into the foreground (measured on both AVDs: `resolveCount` 0, no upstream open, not foreground). The user's Play prepares the song and starts at the saved position (measured).
- **No overwrite:** saving starts only after the load, and the scheduler writes nothing until something changed in this service's lifetime ("armed"). So an empty or failed start, a save in a newer format, or a restore nobody touched leaves the save exactly as it was (tested, `savedAt` included). Clearing the queue does save an empty queue, so it isn't restored or resumed later (tested).
- **Damaged rows** (tested): a row with a blank id, a URI that isn't a `SongUri` of the same song, or a repeated song id (first wins) is dropped alone; negative durations are ignored. The current song is kept if its row is valid (found by song id, else by index); otherwise the next valid song becomes current at position 0. A position below 0 or past a known duration starts at 0. Ranks are rebuilt into a valid order (unranked songs after the ranked ones, in playlist order). No usable row → nothing restored. A newer format → nothing restored and the save left alone. Only counts are logged (`OpenTunePlayback`), never ids, titles or URIs.
- **Exact shuffle order:** `ShuffleOrderKeeper.restore(ids)` keeps the saved order (by song id) and applies it exactly whenever the playlist holds exactly those songs (Media3 resets the order on `setMediaItems` and its own events arrive later). The first real playlist change drops it, and 3F's rules (§3.3) apply from then on. Measured: a 6-song shuffled order survived a service restart exactly, and a song added afterwards went after the current song with the old order kept.
- **Songs sent while the restore loads (D):** `OpenTuneSessionCallback.onAddMediaItems` returns a future that completes only when the start-up restore has finished (`SessionQueueGate.restored`, no thread blocked). Queue edits wait for it too (§3.3). An add then goes after the restored songs, and `play(list)` replaces them (both measured).
- **Playback resumption** (`MediaSession.Callback.onPlaybackResumption` → `QueuePersistence.resumption`): Media3 asks for it when Play reaches an **empty** player. If the queue was changed in this lifetime (e.g. cleared), nothing is resumed. Otherwise the save is loaded again and checked; with `isForPlayback = false` only the songs, start index and position are returned and the player is not touched (tested on a real ExoPlayer); with `isForPlayback = true` the shuffle order, shuffle and repeat are also set up and Media3 plays (measured: a raw `MediaController.play()` on an empty service played the saved song from the saved position). Automatic restore at service start always stays paused.
- **MediaButtonReceiver: not added (decision A).** No receiver and no manifest change, so a headset or Bluetooth Play button **cannot restart a process that is gone**; it works only while the service runs. Revisit with the maintainer.
- **Process death:** tested in 3H by the hand-run `ProcessDeathRestoreTest` (§3.5): the save survived a real kill of the app process on both AVDs, and a new process restored it paused with no provider call. Still under instrumentation, not through a user reopening the app (nothing in the app starts the service before Phase 4).
- **Not verified:** restore after reboot, physical phones, Bluetooth and headset buttons, and the 10 s timer on a device (JVM-tested only).

### 3.5 Final playback verification (Phase 3H, 2026-12-09; emulators only, no live requests)
*Status words: **tested** = an automated or hand-run test passed on the named AVDs; **pending** = not done; nothing below is verified on a physical phone.*

- **Correction (from the 3G report):** the one-off Android 16 failure at `PlaybackControllerModesTest:124` was the **immediate** `assertTrue(rig.state.isPlaying)` right after four asynchronous queue edits (add, play next, remove, move while shuffled), not the shuffle-order check (that is a separate, later `awaitTrue`). The recorded stack went through JUnit's message-less `assertTrue` overload; the shuffle check has a message.
- **Diagnostics added (test code only, §11):** `EventLog` and `QueueRig` event recording, the plain-controller service view (`watchService`), failure reports with both views and all events, thread dumps on every check failure. The check at line 124 stays immediate and strict (decision 3H-4), now with the full state in its message; the wait for the current song to be first after shuffle on (previously unchecked) now fails if it times out.
- **How to tell the causes apart next time** (all in the failure report and the `QueueRig` logcat lines):
  - *Controller estimate:* the app controller's state says not playing while the plain controller (service view) still says `isPlaying=true` and no `isPlaying`/`playbackState` event reached it.
  - *Real player-state change:* the service view shows `BUFFERING`, `IDLE` or a suppression reason, and the event log shows the service events in order.
  - *Resolver or provider delay:* a `provider: resolve … start` with no result, and the `ExoPlayer:Loader` thread parked in `runBlocking` / the resolver.
  - *Data-source stall:* `upstream: open …` without `opened …`, or the loader thread blocked in `SongStreamDataSource` / `FakeHttpUpstream`.
  - *Media3 loading:* no resolve or open at all for the current song (no load started), or repeated failed opens (retry back-off).
- **Stress results (tested):** `PlaybackControllerModesTest` and `PlaybackControllerQueueTest`, 30 runs each per AVD (Pixel 5 Android 16, API 37 Android 17): **120 of 120 runs OK** (2,400 test executions), no failure, so no failure evidence was produced. `ShuffleKeeperStressTest` (200 seeded operations): passed on both AVDs. **Neither intermittent issue recurred; both stay open, cause unknown, not fixed** (the 3G `isPlaying` one-off; the two 3F `BUFFERING` at position 0 hangs). The new diagnostics will record evidence if they come back.
- **Process death (tested, hand-run `ProcessDeathRestoreTest`, both AVDs):**
  1. Install both debug APKs (`gradlew installDebug installDebugAndroidTest`).
  2. `adb shell am instrument -w -e class com.opentune.app.playback.state.ProcessDeathRestoreTest -e melofyProcessDeath step1 com.opentune.app.test/com.opentune.app.HiltTestRunner`: plays 6 tone songs from song 4, shuffle on, repeat ALL, seeks to 12 s, pauses, waits until the debounced save (current song, paused position within 0.5 s, shuffle ranks equal to the service's shuffled order, repeat ALL) is in the file, writes the expected values and its process id to `files/process-death-expected.properties`, and ends without stopping the service.
  3. Host: `adb shell pidof com.opentune.app` must print nothing. Measured: ActivityManager `Force stopping com.opentune.app … finished inst` and `Killing <pid>:com.opentune.app … due to finished inst` (events log `am_kill`); `pidof` empty. The service's `onDestroy` and final save do not run, so the save on disk is the debounced one.
  4. Same command with `step2`: asserts a different process id (Android 16: 12253 → 12308; Android 17: 12072 → 12135, `am_proc_start` for each), that the file holds the saved position before the service starts, then that the service restores the 6 songs, current song, position, exact shuffle order and repeat ALL, `IDLE`, not `playWhenReady`, **0 provider resolves, 0 stream opens, not foreground** (after 2 s), and that Play resumes song 4 at or after the saved position. It deletes the file afterwards.
  - Limits: step 2 runs under instrumentation (not a user reopening Melofy; nothing in the app starts the service before Phase 4); the kill is the instrumentation's force-stop, not a low-memory kill; stream content is re-registered in the new process (it lives in memory).
- **Android 17 emulator checks (tested, instrumented, API 37 build CE2A.260420.051.A2):** `BackgroundAudioMatrixTest`, `PlaybackServiceLifecycleTest` and `QueueRestartTest` (14 tests) passed under `cmd audio` hardening default, `enable` and `throw` (cleared afterwards); every track logged `AfPlaybackCommon: creating track with enforcement level 2 reason NONE shouldHarden 1`; no `ForegroundServiceStartNotAllowedException`. Screen off (`input keyevent KEYCODE_SLEEP`, `mWakefulness=Dozing`) during `AssistedDeviceCheckTest` (45 s): the tone kept playing (position rising every 5 s), the service stayed in the foreground (`isForeground=true`, media notification), 0 refused foreground starts. **This proves function only, not compliance:** instrumentation exempts the app (§3.2). Android 17 background-audio compliance needs a non-instrumented start (a debug harness, deferred to Phase 4, decision 3H-3) and a physical Android 17 device.
- **Physical-device checklist — PENDING, NOT VERIFIED** (no phone or headset available, decision 3H-5; emulator and instrumentation results don't count):
  - [ ] Android 16 physical phone: play, pause, seek, next/previous, queue edits, restore after a real app swipe and a low-memory kill.
  - [ ] Android 17 physical phone: background playback with the screen off for 10+ minutes, started without instrumentation; foreground service and notification; logcat (`OpenTunePlayback`, `AudioFlinger`, `ActivityManager`, `MediaSessionService`), `dumpsys activity services`, `dumpsys media_session`, `dumpsys audio`.
  - [ ] Bluetooth headset: play/pause/next/previous, disconnect pauses playback.
  - [ ] Wired headset: buttons, unplug pauses (becoming-noisy).
  - [ ] Lock-screen and notification controls pressed by hand.
  - [ ] Real network loss and restoration while streaming, then a manual retry (needs live streams; none in 3H, decision 3H-1).
  - [ ] Headset or Bluetooth Play after process death: expected to do nothing (no MediaButtonReceiver, 3G-A / 3H-6).

- **Engine:** AndroidX Media3 `ExoPlayer`, streaming only.
- **Background playback:** `OpenTunePlaybackService : MediaSessionService`. The service owns the single `ExoPlayer` and `MediaSession`. Media3 handles the media notification and foreground-service state (`DefaultMediaNotificationProvider`).
  - Manifest (each change is approved per milestone): `INTERNET` (3B), `WAKE_LOCK`, `FOREGROUND_SERVICE` and `FOREGROUND_SERVICE_MEDIA_PLAYBACK` (3C, added), and the service declared with `foregroundServiceType="mediaPlayback"`, `exported="true"` (lint's `ExportedService` warning suppressed with a comment, because access is checked in the session callback) and the `androidx.media3.session.MediaSessionService` intent filter. `POST_NOTIFICATIONS` is not requested: on the API 37 emulator the media notification appeared without it. Never `READ_MEDIA_AUDIO` or `READ_EXTERNAL_STORAGE`.
  - Upgrading to `MediaLibraryService` (for Android Auto and other browsing clients) is a later, separate decision.
- **UI ↔ player:** the UI never touches `ExoPlayer` directly. It uses `PlaybackController` (§3.3), which wraps a `MediaController` connected through a `SessionToken` and exposes `StateFlow<PlaybackState>` and the queue and transport commands.
- **Live queue:** ExoPlayer's playlist is the live queue (order, shuffle, repeat), so notification and Bluetooth controls behave correctly with no duplicate queue logic. Each `MediaItem.mediaId` is the Melofy `SongId`.
- **Late stream resolution:** queue items store the `SongId`, its `ProviderRef`s and display metadata (title, artists, album, duration, artwork URL), **never a stream URL**. `SongStreamDataSource` (§3.1) asks `PlaybackResolver` for the stream only when ExoPlayer opens the item, so expiring URLs aren't a problem. Phase 3 supports single-file (progressive) streams; HLS or segmented formats need a separate decision.
- **Persistent queue and state (3G, §3.4):** a copy of the queue items, the current index, position, shuffle mode and order, and repeat mode is stored in Room (`queue_item` and `playback_state`, schema version 3; version 2 added `song_match` in 3E.3). They are saved on change (500 ms debounce; every 10 s while playing; on pause, stop and destroy) and restored paused when the service starts, so restoring doesn't depend on the UI. Playback resumption uses `MediaSession.Callback.onPlaybackResumption`.
- **Error recovery (3F, §3.3):** when an item fails, the data source drops its cached stream and resolves once more (§3.1, §8.5). If that fails too, a song-level failure is reported and skipped; a network or unknown failure stops on the song so Play retries it. Playback stops after 3 consecutive song-level failures so a broken queue doesn't loop.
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
- One `SongId` may have many `ProviderRef`s (the table allows it). **Automatic de-duplication is not implemented.** Each new pair gets its own `SongId`. Recordings found by the 3E fallback are **not** added here: they go in the separate `song_match` table (§4.2, §8.5), so `song_identity` keeps its Phase 2 meaning.

### 4.2 Room database (implemented in Phase 2)
- `OpenTuneDatabase` (`opentune.db`), **version 3** (since 3G; 2 since 3E.3), `exportSchema = true`. The Room Gradle plugin writes schemas to `app/schemas/com.opentune.app.data.local.db.OpenTuneDatabase/<version>.json`. These files are committed.
- Tables:
  | Table | Columns | Keys and indexes | Purpose |
  |---|---|---|---|
  | `song_identity` | `song_id`, `provider_id`, `external_id` | PK (`provider_id`, `external_id`), so each provider id maps to one song. Index on `song_id` | Stable Melofy id ↔ provider ids |
  | `search_history` | `normalized_query`, `query`, `searched_at` | PK `normalized_query` (trimmed, lower-case). Index on `searched_at` | Recent searches. Re-searching moves an entry to the top. Kept to the newest 20 |
  | `song_match` (3E.3) | `song_id`, `provider_id`, `external_id`, `confidence` (REAL), `matcher_version` (INTEGER), `matched_at` (epoch ms) | PK (`song_id`, `provider_id`), so one match per song and provider; a new one replaces the old. Index on (`provider_id`, `external_id`) | Recordings on other providers that `TrackMatcher` accepted for a song (§8.5) |
  | `queue_item` (3G) | `position`, `song_id`, `song_uri`, `title`, `artist`, `album`, `artwork_url` (all text nullable except id and URI), `duration_ms`, `shuffle_position` (nullable) | PK `position`. No unique index on `song_id` (a damaged save must still load; duplicates are dropped when read) | The saved queue, in playlist order (§3.4) |
  | `playback_state` (3G) | `id` (always 0), `format_version`, `queue_length`, `current_index`, `current_song_id`, `position_ms`, `shuffle_enabled`, `repeat_mode` (`OFF`/`ONE`/`ALL`, unknown text reads as `OFF`), `saved_at` (epoch ms) | PK `id`; the single row is enforced by `PlaybackQueueDao.writeState` | Current song, position and modes |
- `PlaybackQueueDao`: `replace(items, state)` (delete and insert in one transaction), `writeState(state)` (upsert of row 0) and `snapshot()` (items and state read in one transaction). `RoomPlaybackQueueRepository.load()` gives null when no state row exists; every call returns `AppResult`.
- `song_match` rules (`SongMatchDao.saveIfValid`, one transaction): a match is stored only for a `song_id` that exists in `song_identity` and never for a ref the song already owns; `song_identity` is never changed. `SongMatchRepository` (`RoomSongMatchRepository`): `matchesFor(songId, matcherVersion)` (highest confidence first, then provider id; rows that no longer validate are skipped), `save(match): Boolean`, `remove(songId, ref)`. `SongMatch` validates confidence in (0, 1] and version ≥ 1. No foreign key: a match left behind for a song id that disappears is harmless and never read.
- Migrations: `OpenTuneMigrations.ALL` = [`MIGRATION_1_2`, `MIGRATION_2_3`] (1→2 creates `song_match` and its index, SQL identical to the exported `2.json`; 2→3 (3G) creates `queue_item` and `playback_state`, SQL identical to `3.json`, empty, existing rows untouched) is passed to `addMigrations(...)` in `DatabaseModule`. A schema change means: bump `version`, add a `Migration` to `ALL`, commit the new schema JSON, and add a case to `OpenTuneDatabaseMigrationTest` (`MigrationTestHelper`). No destructive fallback is configured.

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
- Current modules: `CoroutinesModule`, `TimeModule` (`core/di`); `DatabaseModule`, `DataStoreModule`, `NetworkModule` (`@Provides`, third-party objects) and `RepositoryModule` (`@Binds` for the seven repository interfaces, including playback settings, `SongMatchRepository` and `PlaybackQueueRepository` (3G)) in `data/di`; `ProviderModule` in `provider/di` (also `@Binds MatchFallback` → `CatalogMatchFallback`, 3E.4); `YouTubeModule` in `provider/youtube` (the first registered provider, 3D.6); `PlaybackModule` in `playback/di`, which `@Provides` the `@StreamUpstream` HTTP data source factory and the `@ForegroundServiceTimeout` value; `PlaybackControllerModule` in `playback/di` (`@Binds PlaybackController` → `MediaPlaybackController`, 3F). `CoroutinesModule` also provides `@MainDispatcher` (`Dispatchers.Main.immediate`, 3F), used only for Media3 controller calls. Instrumented tests use Hilt's test runner (`HiltTestRunner`) and replace `DataStoreModule`, `DatabaseModule` (3G), `PlaybackModule` and `YouTubeModule` with `@TestInstallIn` modules (§11). The playback service also injects `PlaybackQueueRepository`, `Clock`, `@MainDispatcher`, `@IoDispatcher` and `@ApplicationScope` (3G). Repositories, the registry and DAOs are singletons.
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
- **Domain models:** `Song` (`SongId`, title, `ArtistCredit`s, optional `AlbumCredit`, `Duration`, `Artwork`, `refs: Set<ProviderRef>`, optional `isrc` since 3E.2), `Artist`, `Album`, `Playlist`. Constructors validate input (no blank titles or ids, at least one ref). `ProviderId` is a validated value class.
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
- `PlaybackResolver.resolve(request: StreamRequest, quality, purpose = PLAY)` (3E.2/3E.4) tries the song's own refs exactly like `resolve(refs, quality)` below; only when all of them fail does it hand over to `MatchFallback` (§8.5). `Resolved.via` says how the ref was found: `Direct` or `Matched(confidence, saved)`. A resolver built with the two-argument constructor uses `MatchFallback.None` (own refs only), as tests and hand-wired players do.
- `PlaybackResolver.resolve(refs, quality): StreamResolution` (`Resolved(ref, stream, via)` or `Unavailable(PlaybackFailure)`), own refs only. The per-source rules live in `SourceAttempts` (3E.4, shared with the fallback):
  - Candidate sources: every enabled playback provider in priority order, each with the song's refs (duplicates removed) it `canPlay`. A provider whose `canPlay` throws is skipped.
  - For each source, a fresh cached stream is used first. Otherwise the provider gets 10 s (`PROVIDER_TIMEOUT`). A `Network` error is retried once after 500 ms; other errors are not retried. A provider that throws counts as `Unexpected`. Cancellation is always passed on.
  - The first success is cached and marks the provider `Available`. Timeouts and errors other than `NotFound` mark it `Degraded`. `NotFound` ("not on this provider") leaves health alone.
  - Failure reasons (`domain/model/PlaybackFailure.kt`): `NoPlayableSource` (no enabled provider can play any ref) or `AllSourcesFailed(attempts)`, with one `SourceFailure.Failed(ref, error)` or `SourceFailure.TimedOut(ref)` per source, in order. These are kept out of `AppError` because only playback needs them.
  - `invalidate(ref)` drops cached streams (for HTTP 403/410 during playback, wired in 3B).
  - `warmUp()` (3D.6): every enabled provider that implements the optional `PlaybackWarmUpCapability` does its one-time setup, in parallel, each within `WARM_UP_TIMEOUT` (20 s). Failures, timeouts and throwing providers are ignored and never change health; cancellation is passed on. It returns the ids that warmed up. Warming up never resolves a song or caches a stream.
- `StreamCache` (in memory only, injected `Clock`): keyed by (`ProviderRef`, `AudioQuality`); kept until `expiresAt` minus 60 s, or 30 minutes when the expiry is unknown; at most 200 entries, dropping the soonest-expiring ones. Stream URLs are never written to disk.
- Not in 3A: matching across providers (added in 3E, §8.5), Media3 wiring (3B), and any real provider. Two concurrent resolves of the same song may both call the provider; that is acceptable for now.
- Each provider is self-contained in its own package: client, DTOs, mappers and a Hilt module. Providers never import each other, and third-party library types (e.g. InnerTubeX) never leave the provider's package.

### 8.5 Multi-provider fallback (Phase 3E: implemented, dormant until an approved provider opts in)
When a song can't be played through its own provider, Melofy looks for **the same recording** elsewhere and never substitutes a doubtful match without saying so.

1. **Direct refs first.** `PlaybackResolver` tries each of the song's `ProviderRef`s whose provider is enabled and `canPlay` it, in priority order. Per-provider timeout 10 s. A `Network` failure is retried once; `NotFound` is not retried.
2. **Matching.** If every direct ref fails, the resolver asks other eligible providers (enabled for playback, opted in with `FallbackPlaybackCapability`, catalogue enabled under the same id; YouTube never, D2). It searches them through their existing `CatalogProvider.search` (types = SONG), reusing Phase 2 code instead of duplicating it. There is a total time budget for the whole song (20 s), and 8 s per provider search.
3. **Validation.** `TrackMatcher` (pure Kotlin, unit-tested) scores each candidate:
   - **ISRC:** if both sides have one, equal means a match and different means rejected.
   - **Otherwise:** normalised title (strips "(Official Video)", "feat. …" and similar), artist overlap, and a duration tolerance (planned ±3 s or ±2 %). A matching album adds confidence.
   - **Version markers reject a candidate** when the source doesn't have the same marker: remix, live, cover, instrumental, karaoke, acoustic, sped up / slowed, nightcore, edit, demo, and similar.
   - Only candidates above a high confidence threshold (planned 0.85, tuned with tests) are accepted. Duplicate candidates (same `ProviderRef`) are merged.
4. **Accepted match.** It is saved in the separate `song_match` table (D6, 3E.3) with its confidence and matcher version, so the search isn't repeated; `song_identity` is not changed. A search that found no confident match is remembered in memory for 30 minutes.
5. **No confident match.** The song is reported as unavailable with the reason (no provider, not playable, no confident match, timeout). It is never silently replaced.
- **Stream cache:** keyed by (`ProviderRef`, quality), kept until `expiresAt` minus a safety margin, read from the injected `Clock`. An HTTP 403/410 during playback drops the cache entry and resolves once more.
- **Honest limits:** YouTube results rarely carry ISRCs, and the alternative catalogues are mostly independent or Creative Commons music. Fallback for mainstream songs will usually end in "unavailable".

**3E.1 matcher (implemented 2026-12-09, awaiting review, `provider/resolver/matching`, pure Kotlin; used by the 3E.4 fallback):**
- `TrackDescriptor` (title, artists, album, duration, ISRC, and `live` for a provider's structured live-recording data, which adds the LIVE marker) is all the matcher sees; it knows no provider types. `Isrc.normalize` upper-cases, strips separators and accepts only the 12-character ISRC shape.
- `TextNormalizer`: NFKD folding, accents removed from **Latin letters only** (marks that make another script's letter, such as `й` or `が`, stay), lower case, `&` → "and", apostrophes dropped. No transliteration, so names in different scripts never match without an ISRC. Artist credits are split on `, ; / + & and x vs feat ft featuring with`; a leading "the" and channel suffixes (" - Topic", "VEVO", "Official") are dropped. Similarity = 1 − edit distance / longer length.
- `TitleParser`: splits a title into its core, featured artists and `VersionMarker`s (live, remix, cover, instrumental, karaoke, acoustic, sped up, slowed, nightcore, 8D, edit, extended, demo, a cappella, orchestral, re-recorded such as "Taylor's Version", alternate take, mono, censored/clean, remaster). Decorations (official video/audio, lyrics, visualizer, HD, explicit, original mix, album version, "from …", "prod. …") are ignored. Album names add markers too: unplugged, karaoke, instrumentals, remixes, covers/tribute, and LIVE only for an **explicit** live phrase ("Live at/in/from/on …", "… Live", "Live 2003", "2003 Live", "In Concert", a "(Live)" or "- Live" segment). A bare "live" in an album name ("Live Killers", "Live Through This") is only a flag (`albumMentionsLive`), see rule (4) below (maintainer decision at the 3E.1 review).
- `TrackMatcher.evaluate`: hard rules first, always before any score: (1) different ISRCs → reject; (2) different marker sets → reject; (3) equal ISRCs → accept (confidence 1.0) if durations, when both known, are in tolerance; (4) only one side's album has a bare "live" → reject `UNCONFIRMED_LIVE_ALBUM` (both albums must agree, so a studio album named "Live Through This" matches only a candidate naming that album); (5) otherwise an artist in common, every "feat." artist on one side credited on the other, core titles at least 0.90 alike, both durations known and within max(3 s, 2 %). Then score = 0.40 title + 0.35 artist overlap + 0.20 duration closeness + 0.05 album (a missing album counts 0.5); accept at ≥ 0.85.
- `TrackMatcher.select`: duplicates by key judged once; an ISRC match always ranks first; two metadata matches within 0.05 of each other → `Ambiguous` (neither trusted).
- `MatchConfig` holds every number (threshold, margin, title similarity, tolerances, weights, equivalent markers) and validates them. **Remaster counts as the same recording** (`equivalentMarkers`, provisional, D8). `TrackMatcher.VERSION = 1` is for stored matches later.
- **Corpus result (hand-written, 107 cases: 46 same recording, 61 different):** 0 false accepts at every threshold from 0.70 to 0.95; at 0.85, 40 of 46 same-recording cases accepted. The 6 misses are accepted provisionally (maintainer, 3E.1 review: prefer rejecting uncertain matches): an ISRC that changed with a remaster, an unknown duration, a short song 2 s off with no album, two cross-script names, and a studio album named with "Live" when the other side gives no album. Threshold 0.85 kept, provisional until representative provider data exists. The hard rules, not the threshold, do almost all of the rejecting; with no album, the score needs the durations within about 62 % of the tolerance.

**3E.2 match metadata through the playback pipeline (implemented 2026-12-09, awaiting review; used by the 3E.4 fallback):**
- `Song.isrc` and `CatalogSong.isrc` (optional, default null; YouTube leaves it null). `CatalogSong.toSong` passes it on.
- `MatchMetadata` (`domain/model`): title, artists in order, optional album, duration and ISRC; validated (no blanks, at least one artist, positive duration). `Song.matchMetadata()` builds it, leaving out blank names and albums and non-positive durations, and returns null when no artist name is left.
- `SongUri` parameters: `t` title, `a` artist (repeated, in order), `al` album, `d` duration in whole milliseconds, `isrc`, all percent-encoded (UTF-8), after the refs. Old URIs without them parse exactly as before, and a URI without metadata is written exactly as before.
- **Size limit (D4):** the match part (`&t=…&a=…`) is at most `MAX_MATCH_LENGTH` = 1,024 encoded characters and the whole URI at most `MAX_URI_LENGTH` = 8,192. The constructor refuses metadata over the limit, and refs longer than 7,168 characters (so every `SongUri` fits). `SongUri.of` fits metadata in: the title and first artist are required (otherwise no metadata), then the duration, ISRC, album and further artists in order while they fit. Values are dropped whole, never cut. A duration over 24 hours is dropped. Percent-encoding makes non-Latin text long: about 110 CJK characters for the title alone.
- **Parsing:** unknown parameters or a malformed ref still make the whole URI invalid (as before). Malformed metadata (a repeated single field, a missing title or artist, a blank or badly encoded value, a duration that is not a positive whole number of ASCII digits up to 24 hours, a match part over the limit) drops only the metadata; the song and its refs still parse and play through the direct refs. A URI over 8,192 characters is refused.
- `StreamRequest(songId, refs, match)` (`provider/resolver`): `SongUri.toStreamRequest()` builds it, `SongStreamDataSource` passes it to `PlaybackResolver.resolve(request, quality, purpose)`: `PLAY` for the first resolve, `REFRESH` for the one refresh.

**3E.3 `song_match` persistence (implemented 2026-12-09, awaiting review):** see §4.2. Accepted matches are stored apart from `song_identity`, with confidence, `TrackMatcher.VERSION` and time; only matches of the current matcher version are read.

**3E.4 fallback resolver (implemented 2026-12-09, awaiting review, `provider/resolver`; tested only with fakes):**
- **Opt-in:** a playback provider takes part only if it implements the marker interface `FallbackPlaybackCapability` (`provider/api`). **YouTube does not** (D2, guarded by a unit test), and no other playback provider is registered, so in the running app the fallback never finds an eligible provider and every failure is reported exactly as before. It becomes active only when an approved provider opts in.
- **Eligible provider (D5):** enabled for playback, opted in, and with a catalogue provider of the same id that is enabled in the catalogue settings. Order: playback priority, then id.
- **Order of work** (`CatalogMatchFallback`, after every own ref failed):
  1. **Saved matches** of the current matcher version, on eligible providers, by playback priority then confidence, each through `SourceAttempts` (cache first, 10 s, one network retry). A saved match whose provider answers `NotFound` is removed; other failures keep it. Used for `PLAY` and `REFRESH`, and also when the song carries no match metadata.
  2. Only for `PLAY` with `MatchMetadata`: under a per-song lock (`SongLocks`, so a second player opening the same song waits and then uses the first one's saved match or no-match entry; each caller does its own work, so cancelling one never cancels the other), saved matches are checked again, then the no-match cache, then a **search**.
  3. **Search** (`AlternativeSourceFinder`), all eligible catalogues in parallel, each within `searchBudget` (8 s for both queries): `"title first-artist"`, and only if that gives no usable candidate, the title alone (`SearchType.SONG`, limit `candidateLimit` = 10). Usable = the provider's own id, not a ref already tried, and `canPlay`. `TrackMatcher.select` (3E.1 rules unchanged) judges them: `Selected`, `Ambiguous` or every candidate rejected.
  4. **Play** each provider's accepted recording in playback priority order. The first that plays is saved to `song_match` (a storage failure is ignored: it still plays) and returned as `Matched(confidence, saved = false)`; its stream is cached like any other.
  5. The whole search-and-play has `totalBudget` (20 s); running out gives `FallbackTimedOut`.
- **Failures** (`PlaybackFailure`): with no eligible provider, no metadata, or `REFRESH`, the song's own failure (`NoPlayableSource` / `AllSourcesFailed`, now including any saved matches tried) is returned unchanged. A search gives `NoConfidentMatch(attempts, outcomes)` with one `FallbackOutcome` per provider: `SearchFailed(error)`, `SearchTimedOut`, `NoCandidates`, `NoConfidentCandidate(reasons)` (the matcher's `RejectionReason` names), `Ambiguous(candidates)` or `MatchFailed(sourceFailure)`.
- **No-match cache** (`NoMatchCache`, in memory, `Clock`): a song whose search ended only with `NoCandidates`, `NoConfidentCandidate` or `Ambiguous` is not searched again for `noMatchTtl` (30 min, at most 500 songs); meanwhile it fails with `NoConfidentMatch(recentlySearched = true)`. Search errors, timeouts, failed plays and cancellation are never cached.
- **Health:** catalogue searches never change any provider's health (catalogue or playback). Playing a matched recording reports playback health like any other source.
- **Cancellation** is passed on everywhere; nothing is saved or cached by a cancelled search.
- `FallbackConfig` holds the numbers (D9, provisional, validated). Saved matches don't depend on match metadata (a small extension of the 3E brief, so a song whose URI lost its metadata still plays a known match).
- **Not done:** no alternative provider adapter exists (Audius deferred D1, Jamendo postponed D7, Internet Archive deferred), so nothing in production opts in; the fallback has never run against a real catalogue, and the matcher has never seen real provider data. YouTube is never searched or played for fallback (D2).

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
- **Registration (3D.6):** `YouTubeModule` (in `provider/youtube`) adds `YouTubeCatalogProvider` and `YouTubePlaybackProvider` to the provider sets and builds InnerTubeX like the 3D.2 probe: `InnerTube`, `RemotePlayerConfigStore` with `PlayerConfigRepository.disabled()` (player configuration in memory only, nothing written to disk), `YouTubeCipherService`, `YtConfigParserImpl` and `InnerTubeExtractor`, with no `TokenProvider`. Both use the default settings (enabled, priority 100). Removing the module removes YouTube. Instrumented tests replace it with the empty `testing/NoYouTubeTestModule`, so they never reach YouTube. Nothing in the app connects to the playback service or searches yet (3F, Phase 4), so the running app makes no YouTube request until then; when it does, the service contacts YouTube only on the user's first Play (warm-up, §3.2) or when a song is resolved; starting the service, restoring the queue or connecting a controller makes no YouTube request.
- **3D.7 live measurement (2026-12-08, API 37 emulator, Android 17, host Wi-Fi; two hand runs of `YouTubeLivePlaybackTest`, hardening default and `throw`; a snapshot, not a guarantee):** Melofy's own catalogue and playback providers, resolver, cache, HTTP upstream and `PlayerFactory` player, wired by hand like `YouTubeModule`.
  - Search: 5 of 5 queries returned 5 songs with title, artists, album and duration (first query about 2 s, then 0.6–0.9 s). One artist read "Johann Debussy", as YouTube labelled it.
  - Artwork: 5 of 5 `largeArtworkUrl`s returned a **544 × 544** JPEG (56–121 KB) from `yt3.googleusercontent.com`.
  - Playback: 12 of 12 plays started, progressed and seeked (6 per run). Every stream was Opus, 48 kHz stereo. Time from `play()` to playing: **cold** (no warm-up) 2.8–3.9 s; warm-up itself 4.2–5.6 s; **after warm-up** 0.6–1.7 s; **cached stream** 0.84 s. A seek to 60 % played again and moved 1 s on within 2.2–3.2 s.
  - Not measured: the refresh after a real expiry (URLs last about 29 minutes; covered by fake tests), playback through the service with YouTube (tests replace `YouTubeModule`), physical phones.
- **Known limitations (end of 3D):**
  - Only single-file streams: no SABR (kept off, §14), no HLS, no bounded-range streams (3D.5 skipped). Songs YouTube offers only that way are reported as unavailable. Without a `TokenProvider`, clients that need PO tokens are skipped, so some songs will fail, and a YouTube change can break extraction until InnerTubeX is updated (pinned at v0.13.2, updated only with approval).
  - Search returns songs only (no artists, albums or playlists). ISRCs are usually missing, so cross-provider matching (3E) will rarely confirm YouTube songs.
  - Not verified: refresh after a real stream expiry (about 29 minutes; fake tests only), playback through the service with YouTube, Android 17 background-audio compliance outside instrumentation (needs 3F), lock screen and Bluetooth with real streams, physical phones.
  - The warm-up costs 4–6 s of network work on the first Play of every service lifetime (since 2026-12-09; before that, on every service creation). On that first Play it runs alongside the song's own resolve, which does the same setup, so its benefit is not measured and may be small.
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
3. **Streaming playback engine** (*complete 2026-12-10, emulators only; physical-device checks and the intermittent issues in §3.3 and §3.5 stay open*), on `feature/playback` (created from `feature/catalogue` at `a5a00ae`). Streaming only; no UI, sign-in, Spotify, downloads or crossfade.
   - **3.0 Preparation:** scope correction, provider research, this document. *Done 2026-12-08.*
   - **3A Playback contracts and resolver:** `PlaybackProvider`, `StreamInfo`, separate playback settings, `PlaybackProviderRegistry`, `PlaybackResolver` (timeouts, retry, expiry-aware cache, clear failure reasons). Pure Kotlin, no new dependencies, unit-tested with fakes (§8.4). *Done 2026-12-08, awaiting review.*
   - **3B Media3 engine:** `media3-exoplayer`, audio focus, pause when headphones are unplugged, `SongStreamDataSource` with one-time refresh and cancellation, `StreamLoadErrorPolicy` and `PlayerFactory`. Adds `INTERNET` (§3.1). Network wake mode and `WAKE_LOCK` moved to 3C. *Done 2026-12-08, awaiting review.*
   - **3C Background playback:** `OpenTunePlaybackService`, `MediaSession`, notification and lock-screen controls (`media3-session`). Adds the foreground-service permissions, `WAKE_LOCK`, network wake mode and the service. Only Melofy's own verified controller can add items (§3.2). *Done 2026-12-08, awaiting review. Android 17 compliance outside instrumentation and the physical-phone checks are not verified yet (§3.2).*
   - **3D YouTube provider (primary):** InnerTubeX adapter (catalogue and playback) in `provider/youtube`, through the library's public `InnerTube` and `InnerTubeExtractor` APIs only, with no `TokenProvider`, sign-in or SABR (principle 1). Tested with saved responses, then real playback measured on the emulator and reported separately. *Done 2026-12-08, awaiting review: 3D.1–3D.4, 3D.6 (registration, warm-up) and 3D.7 (live measurement, §8.7); 3D.5 (bounded ranges) skipped because no stream needed it. Non-instrumented Android 17 compliance and physical phones are still not verified.*
   - **3E Alternative providers and fallback:** approved adapters from §8.6, `TrackMatcher`, and fallback (§8.5). Done in small steps, each reviewed before the next. *3E.1 (matching core, normalisation, version markers, scoring, labelled corpus) approved 2026-12-09, with the live-album rule refined. 3E.2 (ISRC fields, `MatchMetadata`, bounded `SongUri` metadata, `StreamRequest`) done 2026-12-09, awaiting review. 3E.3 (`song_match` table, migration 1→2) and 3E.4 (generic fallback resolver, saved matches, no-match cache, refresh through saved matches) done 2026-12-09 in one run with 3E.8 verification, awaiting review. No alternative provider adapter was built (Audius D1, Jamendo D7 and Internet Archive deferred), so the fallback is dormant in production.*
   - **3F Queue and controller:** `PlaybackController`, queue operations, shuffle, repeat, error recovery (§3.3). *Done 2026-12-09 in one run (3F.1 queue logic and classification, 3F.2 service recovery and shuffle order, 3F.3 controller and connection, 3F.4 tests, 3F.5 verification and this document), awaiting review. Decisions D-3F-1 to D-3F-6 (§14). No Room, manifest or dependency change. Manual device checks pending (§3.3).*
   - **3G Persistence:** Room version 3 (`queue_item`, `playback_state`), migration 2→3 with test, restore and playback resumption (§3.4). *Done 2026-12-09 in one run, awaiting review. Decisions 3G-A to 3G-H (§14). Schema change (v3, migration 2→3); no manifest or dependency change; no MediaButtonReceiver. Real process death and physical devices not verified.*
   - **3H Verification and documentation:** *done 2026-12-09 (emulators only, §3.5), awaiting review: corrected the 3G failure description, test-side diagnostics, stress runs, hand-run process-death test, Android 17 emulator checks, full regression. Test code and docs only (no production, manifest, dependency or schema change). Both intermittent issues stay open; physical-device checks pending.*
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
  - Shared JVM fakes live in `app/src/test/.../testing/`: `FakeCatalogProvider`, `FakeSuggestingCatalogProvider`, `FakePlaybackProvider` (queued results, delay, throwing switches, plus the `ref()` / `streamFor()` helpers), `FakeWarmingPlaybackProvider` (a `FakePlaybackProvider` with `PlaybackWarmUpCapability`), `InMemoryProviderSettingsRepository`, `InMemoryPlaybackProviderSettingsRepository`, `InMemorySongIdentityRepository`, `InMemorySongMatchRepository` (same rules as Room: known songs only, never an own ref, one per provider; `failWith` simulates storage errors), `FakeFallbackPlaybackProvider` (a `FakePlaybackProvider` with `FallbackPlaybackCapability`), `MutableClock`, `CatalogFixtures`. The fallback tests build the real resolver, registries, cache and `CatalogMatchFallback` around fakes with `provider/resolver/FallbackTestRig` (`FallbackSong`, `ScriptedCatalog` answering per query). Reuse them before writing new ones.
  - Matching has a labelled corpus, `app/src/test/resources/matching/corpus.json` (hand-written: real song names, illustrative durations and ISRCs, never fetched from a provider). Each case says whether the two tracks are the same recording (`same`) and what the policy should decide (`expect`, optional `reason`). `TrackMatcherCorpusTest` requires zero false accepts and every labelled outcome, and prints a threshold sweep. A change to the matcher or `MatchConfig` must keep it green; add a case for every new false accept or miss found.
  - YouTube JVM tests load scrubbed responses through `provider/youtube/YouTubeFixtures` (`app/src/test/resources/youtube/`) and run the real `InnerTube` client on `createYouTubeHttpClient(MockEngine(...))`.
  - Playback emulator fixtures live in `app/src/androidTest/.../playback/testing/`. None of them touch the network.
    - `TestWav`: an in-memory sine-tone WAV.
    - `ScriptedPlaybackProvider` (also a `PlaybackWarmUpCapability` with `warmUpCount` and a scriptable `onWarmUp`, succeeding at once by default), plus `resolverFor` (builds the real 3A registry, cache and resolver) and `streamAt`.
    - `InMemoryPlaybackSettings`.
    - `FakeHttpUpstream`: serves bytes by URL, honours position and length, returns chosen HTTP errors, and counts opens and closes.
    - `PlaybackTestModule` (`@TestInstallIn`, replaces `PlaybackModule`): a singleton `FakeHttpUpstream` as the `@StreamUpstream`, and a 3 s foreground timeout. `ScriptedProviderTestModule` registers one singleton `ScriptedPlaybackProvider`. `testing/NoYouTubeTestModule` (`@TestInstallIn`, replaces `YouTubeModule` with nothing) keeps YouTube out of every instrumented test.
    - `ServiceTestHarness`: connects a `MediaController` to the real service, runs shell commands through `UiAutomation`, and reads `dumpsys` (service running or in the foreground, media notification, audio-hardening lines for this uid).
    - `QueueRig` (3F): drives the real service through the injected `MediaPlaybackController` with tone songs (`song(id)`, `songs(...)`), keeps one state collector (like a visible screen), scripts per-song provider answers (`answers`), offers `await`/`awaitPlaying`/`assertQueue`, a raw Media3 controller for the shuffled order, and a teardown that clears the queue before stopping the service (while something plays, Media3 can start the service again just after a stop request). Platform transport is driven with `cmd media_session dispatch <key>` and `input keyevent KEYCODE_MEDIA_*`.
  - Instrumented tests run with `com.opentune.app.HiltTestRunner` (`HiltTestApplication`). `testing/TestDataStoreModule` replaces `DataStoreModule` with fresh files for every test, because DataStore allows only one active instance per file in a process. `testing/TestDatabaseModule` (3G) replaces `DatabaseModule` with an in-memory `OpenTuneDatabase` per test, so saved queues never leak between tests.
    - 3G fixtures: `playback/testing/SavedQueues` (saved queues with `test` refs) for the emulator tests; `testing/InMemoryPlaybackQueueRepository` (records every write, `failWith`) and `playback/state/SavedQueueFixtures` for the JVM tests. `QueueRig.stopServiceKeepingQueue()` stops the service as if the app had gone (its final save runs); `startCollecting()` starts a new one, which restores the queue.
    - 3H diagnostics (test code only, no production logging): `EventLog` keeps a timestamped ring buffer (600 lines). `QueueRig` records every change of the app controller's `PlaybackState`, every provider resolve (start and result) and every `FakeHttpUpstream` event (open, failed open, end of data, close; via its `listener`). `watchService()` also connects a plain Media3 controller whose events show the **service's own** player state, without the app controller's local estimates. `check`, `awaitTrue`, `await` and `assertQueue` fail through `fail()`, whose message holds the app controller's state, the plain controller's view (state, `isPlaying`, suppression, queue, shuffled order), provider and stream counts and the last 80 events; it also logs all events and every thread's stack under the tag `QueueRig`. Timeouts were not raised (10 s and 15 s, as before), and immediate checks stay immediate.
    - `playback/player/ShuffleKeeperStressTest` (3H, part of the normal suite): `ShuffleOrderKeeper` on a local, never-prepared ExoPlayer (no audio, no network), 200 queue operations chosen with a fixed seed (add, play next, remove another song, remove the current song, move, shuffle off and on), checking after each (once the main thread is idle) that the shuffled order holds every song once, the current song is first, and the songs that stayed keep their relative order.
    - Stress runs (3H, host): the class is run N times with `am instrument -w -e class …`, clearing logcat before each run and saving the result and `adb logcat -d -v threadtime` for any run that isn't `OK`.
    - `playback/state/ProcessDeathRestoreTest` (3H) is skipped unless run by hand with `-e melofyProcessDeath step1` and then `step2` (procedure in §3.5). Given that argument, `TestDatabaseModule` opens a real file (`opentune-process-death-test.db`) instead of its in-memory database: Hilt refuses `@UninstallModules` for a `@TestInstallIn` module ("should only include modules annotated with both @Module and @InstallIn", checked at compile time), so a per-test replacement isn't possible.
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

## 13. Build baseline (updated 2026-12-10, after Phase 3H, on `feature/playback`)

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
| R8 | `optimization { enable = true }` for release | `assembleRelease` passes with no extra keep rules (release APK 5.9 MB unsigned: 5,923,612 bytes after 3G and unchanged after 3H (test code only), 5,890,804 after 3F, 5,727,180 after 3E, 5,677,952 after 3D; 4.9 MB in 3C; 4.2 MB in 3B; 3.2 MB before Media3) |
| Manifest | `android:name=".OpenTuneApplication"`. `INTERNET` (3B). `WAKE_LOCK`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PLAYBACK` and `OpenTunePlaybackService` (3C). `allowBackup=true` | See §3 and §3.2. The backup policy is an open decision |
| Tests | **Phase 3 completion (2026-12-10): debug and release builds pass (release APK 5,940,028 bytes); 354 unit tests, 0 failures (QueueEdit 7 → 8); lint 0 errors, 12 warnings; targeted run of the whole `com.opentune.app.playback` package on both AVDs, OK (115 tests) on each, skipped hand-run checks included (new: QueueEditById 10 → 13, OpenTuneSessionCallback 11 → 12).** **Id-based queue edits, first step (2026-12-10, `assembleDebug assembleRelease testDebugUnitTest lint connectedDebugAndroidTest --continue` on both AVDs, no `clean`, BUILD SUCCESSFUL): debug and release builds pass (release APK 5,940,016 bytes); 353 unit tests, 0 failures (new: QueueEdit 7); 147 instrumented on each AVD (new: QueueEditById 10, OpenTuneSessionCallback 8 → 11): 143 passed, 0 failed, 4 skipped on each. Lint 0 errors, 12 warnings. The run before it failed: 2 lint errors and one wrong new test (both fixed), plus two emulator-caused failures (§3.3).** **First-Play warm-up (2026-12-09, `assembleDebug assembleRelease testDebugUnitTest lint connectedDebugAndroidTest --continue` on both AVDs, no `clean`): debug and release builds pass (release APK 5,939,996 bytes); 346 unit tests, 0 failures (new: FirstPlayWarmUp 9); 134 instrumented on each AVD (new: FirstPlayWarmUpService 5): API 37 (Android 17) 130 passed, 0 failed, 4 skipped; Pixel 5 (Android 16) 129 passed, **1 failed**, 4 skipped: `ExternalControlsAndLifecycleTest.theConnectionIsReleasedFiveSecondsAfterTheLastCollectorStops` ("not released": the controller was still connected 8.5 s after the last collector stopped). That test only adds to an empty queue (no Play, so no warm-up); not reproduced in 8 reruns of the class on the same AVD (48 executions, all OK); no logcat was saved; **intermittent, cause unknown, open**. Lint 0 errors, 13 warnings (the new one: Compose BOM 2026.12.00 available).** **3H final run (2026-12-09, `clean assembleDebug assembleRelease testDebugUnitTest lint connectedDebugAndroidTest --continue` on both AVDs at once, logcat recorded on each, BUILD SUCCESSFUL): debug and release builds pass; 337 unit tests, 0 failures, 0 skipped; 129 instrumented on each AVD: Pixel 5 (Android 16) 125 passed, 0 failed, 4 skipped; API 37 (Android 17) 125 passed, 0 failed, 4 skipped (the 4 hand-run checks: AssistedDeviceCheck, YouTubeLiveProbe, YouTubeLivePlayback, ProcessDeathRestore); lint 0 errors, 12 warnings. Also in 3H (§3.5): stress runs 120 of 120 OK (ModesTest and QueueTest × 30 per AVD), ProcessDeathRestore step 1 + 2 passed on both AVDs, Android 17 hardening default/enable/throw 14 of 14 each. Intermittent: none recurred; the 3G `isPlaying` one-off and the 3F `BUFFERING` hangs stay open.** 3G final run (2026-12-09, `clean assembleDebug assembleRelease testDebugUnitTest lint connectedDebugAndroidTest --continue` on both AVDs at once, BUILD SUCCESSFUL): debug and release builds pass; 337 unit tests, 0 failures, 0 skipped; 127 instrumented on each AVD: Pixel 5 (Android 16) 124 passed, 0 failed, 3 skipped; API 37 (Android 17) 124 passed, 0 failed, 3 skipped (the hand-run checks); lint 0 errors, 12 warnings.** The run before it failed twice: lint (4 `UnsafeOptInUsageError`s on Media3's `MediaItemsWithStartPosition` in `SessionQueueGate` and `QueuePersistence`, fixed with `@OptIn(UnstableApi::class)`), and one Android 16 failure of `PlaybackControllerModesTest.queueChangesWhileShuffledKeepTheCurrentSong` at line 124: the immediate, message-less `assertTrue(rig.state.isPlaying)` after four asynchronous queue edits (a 3F check; first misreported in the 3G report as the shuffle-order check "current not first after adds", corrected in 3H; the stack went through the message-less `assertTrue` overload). Not reproduced in 16 later runs of that class on the Android 16 AVD (5 + the final full run + 10); it left no state or logs; **intermittent, cause unknown, open** (3H: §3.5). 3F final run: 304 unit tests, 97 instrumented on each AVD (94 passed, 3 skipped). Earlier: 266 unit tests (3E.3/3E.4; 229 at 3E.2, 201 at 3E.1, 144 at 3D.6) and 58 instrumented tests (plus 3 skipped hand-run checks; 3E final run 2026-12-09 on the Pixel 5 AVD, Android 16: 58 passed, 3 skipped; 3E.2 run on the API 37 AVD: 51 passed, 3 skipped), all passing on the Pixel 5 AVD (Android 16) and on the API 37 AVD (Android 17, hardening default, `enable` and `throw`) as of Phase 3C; 3D.8 clean run (2026-12-08) on both AVDs: 50 passed, 3 skipped on each | 3H: ShuffleKeeperStress 1 (200 seeded operations), ProcessDeathRestore 1 (skipped unless `-e melofyProcessDeath step1|step2`). 3G: SavedQueueValidator 16, QueueSnapshots 8, QueuePersister 7, PlaybackPolicies 16 → 18 (restored shuffle order) (JVM); instrumented PlaybackQueuePersistence 9, QueueRestoration 7, QueueRestart 7, QueueResumption 5, migrations 2 → 4 (2→3, chained 1→3). 3F: QueueCommands 12, PlayerSnapshot 5, FutureAwait 5, PlaybackPolicies 16 (classification, failure counting, shuffle orders) (JVM); instrumented PlaybackControllerQueue 13, PlaybackControllerModes 7, FailedItemRecovery 7, ExternalControlsAndLifecycle 6, QueueFallbackPlayback 1, TransportCommands 2. 3E.3/3E.4: CatalogMatchFallbackSearch 17, CatalogMatchFallbackSaved 14, FallbackHelpers 6 (JVM, fakes only); instrumented SongMatchPersistence 6, migrations 2 → 3 (1→2 case). 3E.2: SongUri 4 → 21, MatchMetadata 6, PlaybackResolver 20 → 21; instrumented PlayerPlayback 4 → 5. 3E.1: TrackMatcher 35, TrackMatcherCorpus 4 (107 labelled cases), TitleParser 12, TextNormalizer 10. 3D.3/3D.4: YouTubeSearchMapper 12, YouTubeCatalogProvider 9 (MockEngine + scrubbed fixtures), YouTubePlaybackProvider 13, YouTubeResolverIntegration 6 (fake extractor in the real registry, resolver and cache); 3D.6: PlaybackResolverWarmUp 5. Instrumented 3D.2: YouTubeLiveProbe 1 (skipped unless `-e melofyLiveProbe true`); 3D.7: YouTubeLivePlayback 1 (skipped unless `-e melofyLivePlayback true`). Unit: AppResult 6, DomainModel 6, ProviderRegistry 9, DefaultCatalogRepository 12, DataStore settings 4, SafeApiCall 10, template 1; 3A: PlaybackResolver 20, PlaybackProviderRegistry 10, StreamCache 7, playback DataStore settings 2; 3B: SongUri 4; 3C: ControllerAccessPolicy 8. Instrumented: 3C: PlaybackServiceLifecycle 6, OpenTuneSessionCallback 8, BackgroundAudioMatrix 1, AssistedDeviceCheck 1 (skipped unless `-e melofyAssisted true`); 3B: SongStreamDataSource 15, PlayerPlayback 4; navigation 3, song identity 5, search history 5, migrations 2, template 1 |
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
- **ExoPlayer owns the live queue; Room keeps a restore copy** (schema version 3, after `song_match` took version 2; implemented in 3G, §3.4). Queue items never store stream URLs.
- **Synthetic providers and generated audio** for engine tests; real-world results reported separately.
- **Branch:** `feature/playback` from `feature/catalogue`.
- **SABR stays off** (confirmed after the 3D review, 2026-12-08): single-file streams played every measured song, SABR would need a new streaming client in the player, and YouTube usually expects a PO token with it. Revisit only if single-file streams start failing. PO-token generation stays excluded (principle 1).

### Phase 3E decisions (2026-12-09; several provisional)
- **D1 Audius deferred** until its API terms are reviewed. No key and no integration.
- **D2** No protected YouTube stream extraction for fallback, and no YouTube playback fallback. Any alternative playback provider stays behind the existing provider contracts.
- **D3 Conservative matching, provisional.** Hard rejections always come before confidence scores. The 0.85 threshold is provisional, tuned against the labelled corpus.
- **D4** Match metadata travels in `SongUri` at first, with a strict URI-size limit that is enforced and tested (3E.2+).
- **D5** A fallback provider must be enabled for playback **and** have catalogue search; explicit provider preferences are respected.
- **D6** A separate `song_match` table and its Room migration are approved (3E.3+).
- **D7 Jamendo postponed** until Phase 4 can show its required attribution.
- **D8 Remasters count as the same recording**, provisionally, with tests (`MatchConfig.equivalentMarkers`).
- **D9** The proposed timeouts and cache durations are approved provisionally; they are internal settings, and cancellation is tested.
- **D10** Live provider requests need separate explicit approval each time.
- **Work order:** 3E is done one step at a time, each reported and reviewed before the next.

### Phase 3F decisions (2026-12-09, approved)
- **D-3F-1** No duplicate `SongId`s in the queue: adding a queued song moves or selects it; `play(list)` keeps first copies and adjusts the start index; different `SongId`s are separate entries.
- **D-3F-2** A network (or unknown) failure stops on the song and Play retries it; song-level failures are skipped; stop after 3 consecutive song-level failures; the count resets when a song reaches READY.
- **D-3F-3** External controllers stay `TRANSPORT_ONLY` (§3.2); the security checks are unchanged.
- **D-3F-4** Shuffle on: current song first, the rest random. Shuffle off: playlist order, same current song.
- **D-3F-5** `@MainDispatcher`, a hand-written `ListenableFuture` bridge (no `kotlinx-coroutines-guava`), and a `PlaybackController` interface with a Media3 implementation.
- **D-3F-6** Adding to an empty queue prepares without playing; Play Now inserts after the current song and starts it (a queued song is selected); repeat cycles OFF → ALL → ONE → OFF.

### Phase 3G decisions (2026-12-09, approved)
- **3G-A** `MediaButtonReceiver` postponed: no receiver, no manifest change; a headset or Bluetooth Play can't restart a dead process.
- **3G-B** `onPlaybackResumption`: `isForPlayback = false` returns the saved queue without touching the player; `true` restores and plays. The automatic restore at service start always stays paused.
- **3G-C** Position is saved every 10 s while playing; state changes go through the 500 ms debounced writer; the timer stops when paused, stopped, ended or released.
- **3G-D** Items added while the restore loads wait for it; an add appends to the restored queue, a `play(list)` replaces it; no main- or player-thread blocking.
- **3G-E** Damaged rows are dropped alone; the current song is kept when possible, otherwise the next valid song at position 0; never crash; log counts only.
- **3G-F** `TestDatabaseModule`: an in-memory Room database per instrumented test.
- **3G-G** Schema: `shuffle_position` per item, repeat mode as `OFF`/`ONE`/`ALL` text, no unique index on `song_id`, nullable title, one `playback_state` row (id 0) enforced in code.
- **3G-H** The restore never calls `prepare()` or `play()`: no provider contact, the player stays stopped until the user's Play.

### Phase 3H decisions (2026-12-09, approved)
- **3H-1** No live YouTube or other provider requests in 3H; provider tests stay mocked.
- **3H-2** No debug logging added to production code; diagnostics are test-side (event recording, thread dumps, logcat).
- **3H-3** The debug-only playback harness is deferred to Phase 4.
- **3H-4** The immediate `isPlaying` check (`PlaybackControllerModesTest:124`) stays immediate and strict, with full diagnostics.
- **3H-5** Physical-device verification is pending (no phone or Bluetooth headset available).
- **3H-6** MediaButtonReceiver stays postponed.
- **3H-7** A file-database test setup for the hand-run process-death test (as an instrumentation argument to `TestDatabaseModule`, because Hilt can't uninstall a `@TestInstallIn` module).

### Open (need maintainer approval)
5. Which alternative providers to build (Audius deferred, D1; Jamendo postponed, D7; Internet Archive deferred at the end of 3E; JioSaavn is excluded, §8.6). Each also needs its remaining terms checks, and must implement `FallbackPlaybackCapability` before the 3E.4 fallback can use it. Until one is approved the fallback is dormant.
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
