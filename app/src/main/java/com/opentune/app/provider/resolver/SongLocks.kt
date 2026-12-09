package com.opentune.app.provider.resolver

import com.opentune.app.domain.model.SongId
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * One mutex per song, so two players opening the same song don't run two fallback searches at
 * once: the second waits, then finds the first one's saved match or no-match entry. Each caller
 * still does its own work, so cancelling one never cancels the other. Entries are dropped when
 * nobody holds or waits for them.
 */
internal class SongLocks {
    private class Entry {
        val mutex = Mutex()
        var users = 0
    }

    private val entries = HashMap<SongId, Entry>()

    suspend fun <T> withLock(songId: SongId, block: suspend () -> T): T {
        val entry = synchronized(entries) { entries.getOrPut(songId) { Entry() }.also { it.users++ } }
        try {
            return entry.mutex.withLock { block() }
        } finally {
            synchronized(entries) {
                if (--entry.users == 0) entries.remove(songId)
            }
        }
    }

    /** Songs with a holder or waiter; for tests. */
    fun activeCount(): Int = synchronized(entries) { entries.size }
}
