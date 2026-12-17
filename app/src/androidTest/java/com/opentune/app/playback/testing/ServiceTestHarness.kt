package com.opentune.app.playback.testing

import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.platform.app.InstrumentationRegistry
import com.opentune.app.playback.service.OpenTunePlaybackService
import java.io.FileInputStream
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/** Helpers for tests that drive the real playback service through a [MediaController]. */
object ServiceTestHarness {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    val context: Context get() = instrumentation.targetContext

    /** Runs [block] on the main thread (where controllers and players live) and returns its value. */
    fun <T> onMain(block: () -> T): T {
        val result = AtomicReference<Result<T>>()
        instrumentation.runOnMainSync { result.set(runCatching(block)) }
        return result.get().getOrThrow()
    }

    fun connect(): MediaController {
        val token = SessionToken(context, ComponentName(context, OpenTunePlaybackService::class.java))
        val future = onMain { MediaController.Builder(context, token).buildAsync() }
        return future.get(10, TimeUnit.SECONDS)
    }

    /** Runs a shell command as the shell user (keyevents, dumpsys, media_session). */
    fun shell(command: String): String {
        val descriptor = instrumentation.uiAutomation.executeShellCommand(command)
        return FileInputStream(descriptor.fileDescriptor).use { it.readBytes().decodeToString() }
            .also { descriptor.close() }
    }

    /** Polls [condition] until it holds or [timeoutMs] passes; returns its last value. */
    fun waitUntil(timeoutMs: Long = 10_000, condition: () -> Boolean): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (condition()) return true
            Thread.sleep(50)
        }
        return condition()
    }

    /** How dumpsys names the service, e.g. `com.opentune.app/.playback.service.OpenTunePlaybackService`. */
    private val serviceName get() = ComponentName(context, OpenTunePlaybackService::class.java).flattenToShortString()

    /** The service's `dumpsys activity services` record, or null when it isn't running. */
    fun serviceRecord(): String? {
        val dump = shell("dumpsys activity services ${context.packageName}")
        val start = dump.indexOf(serviceName).takeIf { it >= 0 } ?: return null
        return dump.substring(start).substringBefore("\n  * ServiceRecord", missingDelimiterValue = dump.substring(start))
    }

    fun isServiceRunning(): Boolean = serviceRecord() != null

    fun isServiceInForeground(): Boolean = serviceRecord()?.contains("isForeground=true") == true

    /**
     * `dumpsys audio` entries about background-audio hardening for this app (this uid). The log keeps
     * history, so callers compare against a snapshot taken before the step ([newSince]).
     */
    fun audioHardeningLines(): List<String> = shell("dumpsys audio").lines()
        .filter { "AudioHardening" in it && "${context.packageName} (${android.os.Process.myUid()})" in it }

    fun newSince(snapshot: List<String>): List<String> = audioHardeningLines() - snapshot.toSet()

    fun mediaNotification(): Notification? = context.getSystemService(NotificationManager::class.java)
        .activeNotifications
        .map { it.notification }
        .firstOrNull { it.extras.containsKey(Notification.EXTRA_MEDIA_SESSION) }

    /**
     * Releases [controller] (if any), stops the service and waits until Android has destroyed it. It
     * asks again while it waits: Media3 starts the service once more for its notification just after
     * a pause, and System UI looks in on a media app that has stopped.
     */
    fun stopService(controller: MediaController?) {
        controller?.let { onMain { it.release() } }
        val stopped = waitUntil {
            context.stopService(Intent(context, OpenTunePlaybackService::class.java))
            !isServiceRunning()
        }
        check(stopped) { "playback service still running:\n${serviceRecord()}" }
    }
}
