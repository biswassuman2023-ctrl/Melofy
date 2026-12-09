package com.opentune.app.playback.testing

import androidx.media3.common.Player
import androidx.media3.session.MediaController
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.ArtistCredit
import com.opentune.app.domain.model.Song
import com.opentune.app.domain.model.SongId
import com.opentune.app.playback.controller.ConnectionStatus
import com.opentune.app.playback.controller.MediaPlaybackController
import com.opentune.app.playback.controller.PlaybackState
import com.opentune.app.provider.api.StreamInfo
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals

/**
 * Drives the real playback service through [MediaPlaybackController], with songs served by the
 * scripted provider and the fake HTTP source (generated tones, no network). Keeps one collector
 * on the controller's state so it stays connected, like a visible screen would.
 *
 * 3H diagnostics: every controller state, provider call and fake-stream event is recorded in
 * [events]; [watchService] also records what a plain controller sees of the service's player
 * (Media3 events without this controller's own estimates). A failed check prints the recent
 * events and both views, and logs every thread's stack and all events (tag `QueueRig`).
 */
class QueueRig(
    val controller: MediaPlaybackController,
    val provider: ScriptedPlaybackProvider,
    val upstream: FakeHttpUpstream,
) {
    /** Answers for song ids that must not play (default: a stream of that song's tone). */
    val answers = ConcurrentHashMap<String, AppResult<StreamInfo>>()
    val events = EventLog()
    private val scope = CoroutineScope(Dispatchers.Default)
    private var collector: Job? = null
    private var raw: MediaController? = null

    fun start() {
        provider.onResolve = { ref, _ ->
            events.add("provider", "resolve ${ref.externalId} start")
            val result = answers[ref.externalId] ?: streamAt(url(ref.externalId))
            events.add("provider", "resolve ${ref.externalId} -> ${result::class.simpleName}")
            result
        }
        upstream.listener = { events.add("upstream", it) }
        startCollecting()
    }

    /** Starts the collector that keeps the controller connected (connecting it, which starts the service). */
    fun startCollecting() {
        if (collector?.isActive == true) return
        collector = scope.launch {
            var last: String? = null
            controller.state.collect { state ->
                val brief = state.brief()
                if (brief != last) events.add("app-state", brief)
                last = brief
            }
        }
    }

    /**
     * Stops the service as if the app had gone (3G): no collector, no controller, service stopped
     * (its final queue save then runs). [startCollecting] brings it back, restoring the saved queue.
     */
    fun stopServiceKeepingQueue() {
        stopCollecting()
        releaseRaw()
        disconnect()
        ServiceTestHarness.stopService(null)
    }

    /** Stops the collector that keeps the controller connected. */
    fun stopCollecting() {
        collector?.cancel()
        collector = null
    }

    /** Releases the controller at once, as if no screen were open. */
    fun disconnect() {
        runBlocking { controller.disconnectNow() }
        assertEquals(ConnectionStatus.DISCONNECTED, state.connection)
    }

    fun stop() {
        collector?.cancel()
        // Leave the player idle first: while something plays, Media3 may start the service again
        // for a notification update just after a stop request, and the stop would not hold.
        runBlocking { controller.clearQueue() }
        ServiceTestHarness.waitUntil(5_000) { !state.isPlaying }
        releaseRaw()
        runBlocking { controller.disconnectNow() }
        ServiceTestHarness.stopService(null)
        upstream.listener = null
        scope.cancel()
    }

    fun url(id: String) = "https://cdn.test/$id"

    /** A song whose stream is a tone of [toneMs]. */
    fun song(id: String, toneMs: Int = 30_000): Song {
        upstream.content[url(id)] = TestWav.tone(durationMs = toneMs)
        return Song(SongId(id), "Song $id", listOf(ArtistCredit("Artist")), null, null, null, setOf(provider.ref(id)))
    }

    fun songs(vararg ids: String, toneMs: Int = 30_000) = ids.map { song(it, toneMs) }

    fun id(id: String) = SongId(id)

    fun <T> run(block: suspend MediaPlaybackController.() -> AppResult<T>): AppResult<T> = runBlocking { controller.block() }

    fun ok(block: suspend MediaPlaybackController.() -> AppResult<*>) {
        val result = runBlocking { controller.block() }
        events.add("test", "command -> $result")
        check("command failed: $result", result is AppResult.Success)
    }

    val state: PlaybackState get() = controller.state.value

    fun ids(): List<String> = state.queue.map { it.songId.value }

    /** Fails with the full diagnostics (see the class comment) unless [condition] holds now. */
    fun check(what: String, condition: Boolean) {
        if (!condition) fail(what)
    }

    /** Waits up to [timeoutMs] for [condition]; fails with the full diagnostics otherwise. */
    fun awaitTrue(what: String, timeoutMs: Long = 10_000, condition: () -> Boolean) {
        if (!ServiceTestHarness.waitUntil(timeoutMs) { condition() }) fail("timed out after $timeoutMs ms: $what")
    }

    /** Waits until the state satisfies [condition]; fails with the full diagnostics otherwise. */
    fun await(what: String, timeoutMs: Long = 15_000, condition: (PlaybackState) -> Boolean): PlaybackState {
        awaitTrue(what, timeoutMs) { condition(state) }
        return state
    }

    fun fail(what: String): Nothing {
        events.add("test", "FAILED: $what")
        val report = buildString {
            appendLine(what)
            appendLine("app controller state: $state")
            appendLine("service (plain controller): ${serviceView()}")
            appendLine("provider resolves: ${provider.resolveCount}, stream opens: ${upstream.openedSpecs.size}")
            appendLine("recent events:")
            append(events.tail())
        }
        events.log(what)
        logThreads(what)
        throw AssertionError(report)
    }

    /** Logs every thread's stack (tag `QueueRig`), to show where a load is stuck when a wait times out. */
    private fun logThreads(what: String) {
        Thread.getAllStackTraces().forEach { (thread, stack) ->
            val frames = stack.joinToString("\n") { "  at $it" }
            android.util.Log.w("QueueRig", "timed out ($what) thread ${thread.name}:\n$frames")
        }
    }

    fun awaitPlaying(id: String, timeoutMs: Long = 15_000) =
        await("$id playing", timeoutMs) { it.isPlaying && it.currentEntry?.songId?.value == id }

    fun assertQueue(vararg expected: String, current: String? = null) {
        check("queue ${ids()} != ${expected.toList()}", ids() == expected.toList())
        current?.let { check("current ${state.currentEntry?.songId?.value} != $it", state.currentEntry?.songId?.value == it) }
    }

    /** A plain Media3 controller to the same service, for what [PlaybackState] doesn't show (shuffle order). */
    fun rawController(): MediaController = raw ?: ServiceTestHarness.connect().also {
        raw = it
        ServiceTestHarness.onMain { it.addListener(RawEvents()) }
    }

    /** Connects the plain controller now, so the service's own player events are recorded from here on. */
    fun watchService() {
        rawController()
    }

    private fun releaseRaw() {
        raw?.let { ServiceTestHarness.onMain { it.release() } }
        raw = null
    }

    /** The playlist indices in shuffled playing order, as Media3 will play them. */
    fun shuffledOrder(): List<Int> {
        val controller = rawController() // connects through onMain itself, so not from inside it
        return ServiceTestHarness.onMain { orderOf(controller) }
    }

    /** What the plain controller (the service's own state, without this controller's estimates) sees. */
    fun serviceView(): String {
        val controller = raw ?: return "(not connected)"
        return ServiceTestHarness.onMain {
            val ids = (0 until controller.mediaItemCount).map { controller.getMediaItemAt(it).mediaId }
            "state=${stateName(controller.playbackState)} isPlaying=${controller.isPlaying} " +
                "playWhenReady=${controller.playWhenReady} suppression=${controller.playbackSuppressionReason} " +
                "current=${controller.currentMediaItemIndex} position=${controller.currentPosition} " +
                "queue=$ids shuffle=${controller.shuffleModeEnabled} shuffled=${orderOf(controller).map { ids.getOrNull(it) }}"
        }
    }

    private fun orderOf(controller: MediaController): List<Int> {
        val timeline = controller.currentTimeline
        val order = mutableListOf<Int>()
        var index = timeline.getFirstWindowIndex(true)
        while (index >= 0 && order.size < timeline.windowCount) {
            order += index
            index = timeline.getNextWindowIndex(index, Player.REPEAT_MODE_OFF, true)
        }
        return order
    }

    private inner class RawEvents : Player.Listener {
        override fun onEvents(player: Player, playerEvents: Player.Events) {
            val names = (0 until playerEvents.size()).map { eventName(playerEvents.get(it)) }
            events.add(
                "service",
                "$names state=${stateName(player.playbackState)} isPlaying=${player.isPlaying} " +
                    "playWhenReady=${player.playWhenReady} current=${player.currentMediaItemIndex} " +
                    "items=${player.mediaItemCount} position=${player.currentPosition}",
            )
        }
    }

    private fun PlaybackState.brief(): String =
        "connection=$connection status=$status isPlaying=$isPlaying playWhenReady=$playWhenReady " +
            "current=${currentEntry?.songId?.value} items=${queue.size} shuffle=$shuffleEnabled repeat=$repeatMode " +
            "problem=${problem?.kind}"

    private companion object {
        fun stateName(state: Int) = when (state) {
            Player.STATE_IDLE -> "IDLE"
            Player.STATE_BUFFERING -> "BUFFERING"
            Player.STATE_READY -> "READY"
            Player.STATE_ENDED -> "ENDED"
            else -> "?$state"
        }

        fun eventName(event: Int) = when (event) {
            Player.EVENT_TIMELINE_CHANGED -> "timeline"
            Player.EVENT_MEDIA_ITEM_TRANSITION -> "transition"
            Player.EVENT_IS_LOADING_CHANGED -> "loading"
            Player.EVENT_PLAYBACK_STATE_CHANGED -> "playbackState"
            Player.EVENT_PLAY_WHEN_READY_CHANGED -> "playWhenReady"
            Player.EVENT_PLAYBACK_SUPPRESSION_REASON_CHANGED -> "suppression"
            Player.EVENT_IS_PLAYING_CHANGED -> "isPlaying"
            Player.EVENT_REPEAT_MODE_CHANGED -> "repeat"
            Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED -> "shuffle"
            Player.EVENT_PLAYER_ERROR -> "error"
            Player.EVENT_POSITION_DISCONTINUITY -> "discontinuity"
            Player.EVENT_TRACKS_CHANGED -> "tracks"
            Player.EVENT_MEDIA_METADATA_CHANGED -> "metadata"
            else -> "#$event"
        }
    }
}
