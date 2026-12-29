package com.opentune.app.data.update

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.preferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import java.io.IOException
import java.time.Instant
import javax.inject.Inject
import javax.inject.Qualifier
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

/** The DataStore file with whether Melofy may look for updates and what it found. Not in Android's backup. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
internal annotation class UpdateDataStore

/** [found] is the newest release seen, [laterVersion] the one the user put off at [laterAt]. */
internal data class SavedUpdates(
    val looksByItself: Boolean,
    val checkedAt: Instant?,
    val found: FoundRelease?,
    val laterVersion: String?,
    val laterAt: Instant?,
)

/** On when nothing was chosen. A file that can't be read counts as **off**: the user may have turned it off. */
internal class UpdateSettings @Inject constructor(@param:UpdateDataStore private val file: DataStore<Preferences>, private val json: Json) {

    val saved: Flow<SavedUpdates> = file.data
        .catch { error -> if (error is IOException) emit(updatesOff()) else throw error }
        .map { saved ->
            SavedUpdates(
                looksByItself = saved[LOOKS] ?: true,
                checkedAt = saved[CHECKED_AT]?.let(Instant::ofEpochMilli),
                found = saved[FOUND]?.let { runCatching { json.decodeFromString<FoundRelease>(it) }.getOrNull() },
                laterVersion = saved[LATER_VERSION],
                laterAt = saved[LATER_AT]?.let(Instant::ofEpochMilli),
            )
        }

    suspend fun read(): SavedUpdates = saved.first()

    suspend fun setLooksByItself(enabled: Boolean) = edit { file.edit { it[LOOKS] = enabled } }

    suspend fun checked(at: Instant, found: FoundRelease?) = edit {
        file.edit {
            it[CHECKED_AT] = at.toEpochMilli()
            if (found == null) it.remove(FOUND) else it[FOUND] = json.encodeToString(found)
        }
    }

    suspend fun later(version: String, at: Instant) = edit {
        file.edit {
            it[LATER_VERSION] = version
            it[LATER_AT] = at.toEpochMilli()
        }
    }

    /** A disk that can't be written costs a reminder at most. */
    private suspend fun edit(change: suspend () -> Unit) = try {
        change()
    } catch (_: IOException) {
    }
}

private val LOOKS = booleanPreferencesKey("looks_by_itself")
private val CHECKED_AT = longPreferencesKey("checked_at")
private val FOUND = stringPreferencesKey("found")
private val LATER_VERSION = stringPreferencesKey("later_version")
private val LATER_AT = longPreferencesKey("later_at")

/** What a damaged file is begun again with. */
internal fun updatesOff(): Preferences = preferencesOf(LOOKS to false)
