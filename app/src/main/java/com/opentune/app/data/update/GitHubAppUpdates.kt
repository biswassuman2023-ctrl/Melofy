package com.opentune.app.data.update

import com.opentune.app.core.common.result.AppResult
import com.opentune.app.data.remote.safeApiCall
import com.opentune.app.domain.model.AppUpdate
import com.opentune.app.domain.model.UpdateCheck
import com.opentune.app.domain.model.UpdateProblem
import com.opentune.app.domain.model.UpdateStage
import com.opentune.app.domain.model.UpdateState
import com.opentune.app.domain.repository.AppUpdateRepository
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.HttpTimeoutConfig
import io.ktor.client.plugins.timeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpHeaders
import io.ktor.utils.io.readAvailable
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.time.Clock
import java.time.Duration
import java.time.Instant
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Updates from Melofy's releases on GitHub. Asking for the latest release tells GitHub the phone's
 * address on the internet and Melofy's version, and nothing about the user.
 *
 * What is fetched is used only if its size and checksum are the release's and it is a newer Melofy
 * with the same signature. [folder] holds that one file and nothing else.
 */
internal class GitHubAppUpdates(
    private val http: HttpClient,
    private val settings: UpdateSettings,
    private val installer: UpdateInstaller,
    private val folder: File,
    private val version: String,
    private val clock: Clock,
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher,
    private val room: () -> Long = { folder.usableSpace },
) : AppUpdateRepository {

    private val current = MutableStateFlow(UpdateState())
    override val state: StateFlow<UpdateState> = current.asStateFlow()
    override val looksByItself: Flow<Boolean> = settings.saved.map { it.looksByItself }.distinctUntilChanged()
    override suspend fun setLooksByItself(enabled: Boolean) = settings.setLooksByItself(enabled)

    private val gate = Mutex()
    private var known: FoundRelease? = null
    private var hasRead = false
    private var failedAt: Instant? = null

    override suspend fun check(asked: Boolean): Boolean = gate.withLock {
        val saved = settings.read()
        readOnce(saved)
        if (!asked && !saved.looksByItself) return false
        val now = clock.instant()
        if (!isFetching && (asked || isDue(saved, now))) ask(now)
        val update = known ?: return false
        asked || saved.laterVersion != update.version || saved.laterAt?.isWithin(PUT_OFF, now) != true
    }

    /** What an earlier start of Melofy found and perhaps fetched; after an update, its file goes. */
    private suspend fun readOnce(saved: SavedUpdates) {
        if (hasRead) return
        hasRead = true
        val found = saved.found?.takeIf { isNewer(it.version, version) && it.url.startsWith(ReleaseFeed.FILES) }
        show(found, isHere = found != null && withContext(io) { fileOf(found).length() == found.size })
        if (current.value.stage != UpdateStage.Ready) withContext(io) { empty() }
    }

    private fun isDue(saved: SavedUpdates, now: Instant): Boolean =
        saved.checkedAt?.isWithin(EVERY, now) != true && failedAt?.isWithin(AFTER_FAILURE, now) != true

    private suspend fun ask(now: Instant) {
        current.update { it.copy(check = UpdateCheck.RUNNING) }
        val answer = safeApiCall {
            http.get(ReleaseFeed.LATEST) {
                header(HttpHeaders.UserAgent, userAgent)
                header(HttpHeaders.Accept, "application/vnd.github+json")
            }.body<GitHubRelease>()
        }
        when (answer) {
            is AppResult.Failure -> {
                failedAt = now
                current.update { it.copy(check = UpdateCheck.FAILED) }
            }
            is AppResult.Success -> {
                failedAt = null
                val found = answer.value.newerThan(version)
                settings.checked(now, found)
                if (found != known) {
                    withContext(io) { empty() }
                    show(found, isHere = false)
                }
                current.update { it.copy(check = UpdateCheck.UP_TO_DATE) }
            }
        }
    }

    private fun show(found: FoundRelease?, isHere: Boolean) {
        known = found
        current.update {
            it.copy(
                update = found?.let { new -> AppUpdate(new.version, new.notes, new.size) },
                stage = if (isHere) UpdateStage.Ready else UpdateStage.Offered,
            )
        }
    }

    override suspend fun later() {
        known?.let { settings.later(it.version, clock.instant()) }
    }

    @Synchronized
    override fun download() {
        val release = known ?: return
        if (isFetching) return
        reach(UpdateStage.Downloading(0f))
        scope.launch { reach(fetch(release)) }
    }

    private val isFetching: Boolean get() = current.value.stage is UpdateStage.Downloading

    private fun reach(stage: UpdateStage) = current.update { it.copy(stage = stage) }

    private suspend fun fetch(release: FoundRelease): UpdateStage = withContext(io) {
        val part = File(folder, "update.part")
        try {
            empty()
            folder.mkdirs()
            if (room() < release.size + SPARE_BYTES) return@withContext UpdateStage.Failed(UpdateProblem.NO_SPACE)
            http.prepareGet(release.url) {
                timeout {
                    requestTimeoutMillis = HttpTimeoutConfig.INFINITE_TIMEOUT_MS
                    socketTimeoutMillis = SILENCE.inWholeMilliseconds
                }
                header(HttpHeaders.UserAgent, userAgent)
                header(HttpHeaders.AcceptEncoding, "identity")
            }.execute { receive(it, part, release.size) }
            val file = fileOf(release)
            if (!part.renameTo(file)) throw IOException("The file couldn't be renamed")
            if (isRight(file, release)) return@withContext UpdateStage.Ready
            empty()
            UpdateStage.Failed(UpdateProblem.DAMAGED)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Whatever it was, the card must not say "Downloading" for ever.
            part.delete()
            UpdateStage.Failed(if (room() < SPARE_BYTES / 2) UpdateProblem.NO_SPACE else UpdateProblem.CONNECTION)
        }
    }

    private suspend fun receive(response: HttpResponse, part: File, whole: Long) {
        val channel = response.bodyAsChannel()
        val buffer = ByteArray(BUFFER)
        var written = 0L
        var told = TimeSource.Monotonic.markNow()
        FileOutputStream(part).use { out ->
            while (true) {
                val read = channel.readAvailable(buffer, 0, buffer.size)
                // Longer than it was said to be: the check that follows refuses it.
                if (read == -1 || written > whole) break
                out.write(buffer, 0, read)
                written += read
                if (told.elapsedNow() >= TELL_EVERY) {
                    told = TimeSource.Monotonic.markNow()
                    reach(UpdateStage.Downloading((written.toFloat() / whole).coerceIn(0f, 1f)))
                }
            }
            out.fd.sync()
        }
        if (written < whole) throw IOException("The file isn't all there")
    }

    override fun mayInstall(): Boolean = installer.isAllowed()

    override suspend fun install() {
        val release = known ?: return
        if (current.value.stage != UpdateStage.Ready) return
        // Looked at again: it may have lain there for days.
        val file = fileOf(release)
        if (!withContext(io) { isRight(file, release).also { if (!it) empty() } }) return reach(UpdateStage.Failed(UpdateProblem.DAMAGED))
        if (!installer.open(file)) reach(UpdateStage.Failed(UpdateProblem.INSTALLER))
    }

    private fun isRight(file: File, release: FoundRelease): Boolean =
        file.length() == release.size && (release.sha256 == null || sha256Of(file) == release.sha256) && installer.accepts(file)

    private fun sha256Of(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(BUFFER)
            while (true) {
                val read = input.read(buffer)
                if (read == -1) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun fileOf(release: FoundRelease) = File(folder, "Melofy-${release.version}.apk")

    private fun empty() {
        folder.listFiles()?.forEach { it.delete() }
    }

    /** False for a time in the future too, so a clock set back can't silence anything for long. */
    private fun Instant.isWithin(span: Duration, now: Instant): Boolean = Duration.between(this, now).let { !it.isNegative && it < span }

    private val userAgent = "Melofy v$version (${ReleaseFeed.PROJECT})"

    private companion object {
        const val BUFFER = 64 * 1024

        /** Android needs room of its own to install. */
        const val SPARE_BYTES = 100L * 1024 * 1024
        val TELL_EVERY = 200.milliseconds
        val SILENCE = 30.seconds
        val EVERY: Duration = Duration.ofDays(1)
        val AFTER_FAILURE: Duration = Duration.ofHours(1)
        val PUT_OFF: Duration = Duration.ofDays(3)
    }
}
