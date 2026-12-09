package com.opentune.app.playback.testing

import android.os.SystemClock
import android.util.Log

/**
 * A timestamped ring buffer of test-side observations (3H): controller states, Media3 events
 * seen by a plain controller, provider calls and fake-stream opens. Printed when a check fails,
 * so a one-off failure leaves evidence. Holds test song ids only, never a real URL.
 */
class EventLog(private val capacity: Int = 600) {
    private val start = SystemClock.elapsedRealtime()
    private val lines = ArrayDeque<String>()

    @Synchronized
    fun add(source: String, text: String) {
        val elapsed = SystemClock.elapsedRealtime() - start
        lines.addLast("+${elapsed}ms [${Thread.currentThread().name}] $source: $text")
        while (lines.size > capacity) lines.removeFirst()
    }

    @Synchronized
    fun lines(): List<String> = lines.toList()

    /** The last [count] lines, for a failure message. */
    fun tail(count: Int = 80): String = lines().takeLast(count).joinToString("\n")

    /** Writes every line to logcat (tag `QueueRig`), in chunks that logcat won't cut. */
    fun log(header: String) {
        Log.w(TAG, "=== $header: ${lines().size} events ===")
        lines().chunked(20).forEach { Log.w(TAG, it.joinToString("\n")) }
    }

    private companion object {
        const val TAG = "QueueRig"
    }
}
