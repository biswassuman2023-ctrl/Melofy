package com.opentune.app.data.account

import com.opentune.app.core.common.dispatcher.IoDispatcher
import com.opentune.app.core.secret.SecretBox
import com.opentune.app.domain.model.MelofyAccount
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import java.time.DateTimeException
import java.time.Instant
import javax.inject.Inject
import javax.inject.Qualifier
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Where the sign-in is kept: a file Android never backs up. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
internal annotation class AccountSessionFile

/** A sign-in as the server gave it. Not a data class, so that its tokens can't end up in a log. */
@Serializable
internal class AccountSession(
    /** The project it belongs to: its tokens are never sent to another. */
    val project: String,
    val accessToken: String,
    val refreshToken: String,
    /** Seconds since 1970. */
    val expiresAt: Long,
    val user: SavedUser,
) {
    fun of(user: SavedUser) = AccountSession(project, accessToken, refreshToken, expiresAt, user)

    override fun toString() = "AccountSession(hidden)"
}

@Serializable
internal class SavedUser(
    val id: String,
    val name: String? = null,
    val email: String? = null,
    val picture: String? = null,
    val createdAt: String? = null,
) {
    fun toAccount() = MelofyAccount(id, name, email, picture, createdAt?.let(::instantOrNull))

    override fun toString() = "SavedUser(hidden)"
}

private fun instantOrNull(text: String): Instant? = try {
    Instant.parse(text)
} catch (_: DateTimeException) {
    null
}

/**
 * The sign-in on disk, locked with the phone's own key ([SecretBox]). One that can't be unlocked or
 * read counts as none: the user signs in again.
 */
internal class AccountSessions @Inject constructor(
    @param:AccountSessionFile private val file: File,
    private val box: SecretBox,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) {
    suspend fun read(): AccountSession? = withContext(io) {
        try {
            if (file.exists()) Json.decodeFromString(AccountSession.serializer(), box.unlock(file.readBytes()).decodeToString()) else null
        } catch (_: IOException) {
            null
        } catch (_: GeneralSecurityException) {
            null
        } catch (_: SerializationException) {
            null
        }
    }

    /** False when it couldn't be kept; the one before is then still there. */
    suspend fun save(session: AccountSession): Boolean = withContext(io) {
        try {
            file.parentFile?.mkdirs()
            val next = File(file.parentFile, "${file.name}.tmp")
            next.writeBytes(box.lock(Json.encodeToString(AccountSession.serializer(), session).toByteArray()))
            next.renameTo(file)
        } catch (_: IOException) {
            false
        } catch (_: GeneralSecurityException) {
            false
        }
    }

    suspend fun forget() {
        withContext(io) { file.delete() }
    }
}
