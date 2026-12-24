package com.opentune.app.provider.opensubsonic

import com.opentune.app.core.common.dispatcher.IoDispatcher
import com.opentune.app.core.secret.SecretBox
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import javax.inject.Inject
import javax.inject.Qualifier
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** Where the sign-in is kept: a file Android never backs up. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
internal annotation class ServerAccountFile

/**
 * The one server the user has connected, if any, locked on disk with [SecretBox]. A file that can't
 * be unlocked (the phone's keys were reset) counts as no server: the user signs in again.
 */
@Singleton
internal class ServerAccounts @Inject constructor(
    @param:ServerAccountFile private val file: File,
    private val box: SecretBox,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) {
    private class Read(val account: ServerAccount?)

    private val mutex = Mutex()
    private val state = MutableStateFlow<Read?>(null)

    val account: Flow<ServerAccount?> = flow {
        readOnce()
        emitAll(state.filterNotNull().map { it.account })
    }

    suspend fun current(): ServerAccount? = account.first()

    /** False when it couldn't be kept; then nothing changes. */
    suspend fun save(account: ServerAccount): Boolean = mutex.withLock {
        val saved = withContext(io) {
            try {
                file.parentFile?.mkdirs()
                val next = File(file.parentFile, "${file.name}.tmp")
                next.writeBytes(box.lock(Json.encodeToString(ServerAccount.serializer(), account).toByteArray()))
                next.renameTo(file)
            } catch (_: IOException) {
                false
            } catch (_: GeneralSecurityException) {
                false
            }
        }
        if (saved) state.value = Read(account)
        saved
    }

    suspend fun forget() = mutex.withLock {
        withContext(io) { file.delete() }
        state.value = Read(null)
    }

    private suspend fun readOnce() {
        if (state.value != null) return
        mutex.withLock {
            if (state.value == null) state.value = Read(withContext(io) { read() })
        }
    }

    private fun read(): ServerAccount? = try {
        if (file.exists()) Json.decodeFromString(ServerAccount.serializer(), box.unlock(file.readBytes()).decodeToString()) else null
    } catch (_: IOException) {
        null
    } catch (_: GeneralSecurityException) {
        null
    } catch (_: SerializationException) {
        null
    }
}
