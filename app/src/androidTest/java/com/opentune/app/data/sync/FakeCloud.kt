package com.opentune.app.data.sync

import com.opentune.app.data.account.Reply
import java.util.TreeMap
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The cloud's rules (`supabase/migrations/20261224180000_library_sync.sql`) in memory, line for
 * line, for tests that can't have a server. The token is the user. That both decide alike is
 * checked by running `SyncRandomTest` against real Postgres too (CLAUDE.md §7.22).
 */
internal class FakeCloud(private val clock: () -> Long = System::currentTimeMillis) : CloudLibrary {
    private class Field(var at: Long, var by: String, var seq: Long)
    private class Favourite(val song: String, var on: Boolean, var added: Long, val field: Field, var quiet: String?, var rev: Long)
    private class Playlist(val id: String, var name: String, val created: Long, val named: Field, var quiet: String?, var rev: Long) {
        var deleted = false
        var gone: Field? = null
    }
    private class Track(val playlist: String, val song: String, var on: Boolean, var added: Long, val listed: Field, var rank: String, val placed: Field, var quiet: String?, var rev: Long)
    private class Library {
        var head = 0L
        val turns = HashMap<String, Long>()
        val songs = HashMap<String, CloudSong>()
        val favourites = TreeMap<String, Favourite>()
        val playlists = TreeMap<String, Playlist>()
        val tracks = TreeMap<String, Track>()
        fun tracksOf(id: String) = tracks.values.filter { it.playlist == id }
    }

    private class Refused(val status: Int, val code: String) : Exception()

    private val libraries = HashMap<String, Library>()
    private val lock = Mutex()
    var pushes = 0
    var sent = 0
    var pulled = 0

    /** As when the account is deleted, or the project is set back. */
    fun delete(user: String) { libraries.remove(user); choices.remove(user); played.remove(user) }
    fun has(user: String) = user in libraries

    override suspend fun push(token: String, phone: String, turn: Long, changes: List<CloudChange>): Reply<CloudAnswer> = lock.withLock {
        pushes++
        sent += changes.size
        if (turn <= (libraries[token]?.turns?.get(phone) ?: 0)) return Reply.Denied(500, "55000")
        // All or none: a refusal must leave no trace, so what would be refused is looked for first.
        val library = libraries.getOrPut(token, ::Library)
        try {
            check(library, changes)
        } catch (e: Refused) {
            return Reply.Denied(e.status, e.code)
        }
        library.turns[phone] = turn
        val lost = ArrayList<CloudRow>()
        changes.forEach { library.change(phone, it, minOf(it.at, clock()), lost) }
        Reply.Given(CloudAnswer(lost))
    }

    private fun check(library: Library, changes: List<CloudChange>) {
        val made = HashSet(library.playlists.keys)
        changes.forEach {
            if (it.song?.title == "refuse me") throw Refused(400, "23514")
            if (it.kind == PLAYLIST && it.deleted != true) made += it.id!!
            if (it.kind in setOf(TRACK, PLACE) && it.id !in made) throw Refused(409, "23503")
        }
    }

    private fun wins(seen: Boolean, was: Field, by: String, at: Long) = seen || was.by == by || at > was.at || (at == was.at && by > was.by)

    private fun Library.change(phone: String, c: CloudChange, at: Long, lost: MutableList<CloudRow>) {
        if (c.kind == FAVOURITE) return favourite(phone, c, at, lost)
        val id = c.id!!
        val playlist = playlists[id]
        if (c.kind == PLAYLIST && c.deleted == true) {
            if (playlist == null || playlist.deleted || (playlist.named.by == phone && c.seq < playlist.named.seq)) return
            val unseen = playlist.rev > c.base && playlist.quiet != phone || tracksOf(id).any { it.rev > c.base && it.quiet != phone }
            if (unseen) return tellAll(playlist)
            playlist.deleted = true
            playlist.gone = Field(at, phone, c.seq)
            playlist.quiet = phone
            playlist.rev = ++head
            return
        }
        if (playlist?.deleted == true) {
            val gone = playlist.gone!!
            if (c.first && at <= gone.at) {
                lost += playlist.row()
                return
            }
            if (gone.by == phone && c.seq < gone.seq) return
            playlist.deleted = false
            tellAll(playlist)
        }
        if (c.kind == PLAYLIST) {
            when {
                playlist == null -> playlists[id] = Playlist(id, c.name!!, c.created!!, Field(at, phone, c.seq), phone, ++head)
                playlist.named.by == phone && playlist.named.seq >= c.seq -> Unit
                wins(playlist.rev <= c.base || playlist.quiet == phone, playlist.named, phone, at) -> {
                    playlist.name = c.name!!
                    playlist.named.set(at, phone, c.seq)
                    playlist.quiet = phone
                    playlist.rev = ++head
                }
                playlist.name != c.name -> lost += playlist.row()
            }
            return
        }
        track(phone, id, c, at, lost)
    }

    private fun Library.track(phone: String, id: String, c: CloudChange, at: Long, lost: MutableList<CloudRow>) {
        val key = c.song!!.key
        val track = tracks["$id $key"]
        if (track == null) {
            if (c.kind == TRACK && c.on == true) {
                save(c.song!!)
                tracks["$id $key"] = Track(id, key, true, c.added!!, Field(at, phone, c.seq), c.rank!!, Field(at, phone, c.seq), phone, ++head)
            }
            return
        }
        val listed = c.kind == TRACK && !(track.listed.by == phone && track.listed.seq >= c.seq)
        val placed = (c.kind == PLACE || c.on == true) && !(track.placed.by == phone && track.placed.seq >= c.seq)
        if (!listed && !placed) return
        val seen = track.rev <= c.base || track.quiet == phone
        var changed = false
        if (listed && wins(seen, track.listed, phone, at)) {
            track.on = c.on!!
            c.added?.let { track.added = it }
            track.listed.set(at, phone, c.seq)
            changed = true
        }
        if (placed && wins(seen, track.placed, phone, at)) {
            track.rank = c.rank!!
            track.placed.set(at, phone, c.seq)
            changed = true
        }
        if (changed) {
            track.rev = ++head
            track.quiet = phone.takeIf { seen }
        }
        if (!seen) lost += track.row(this)
    }

    private fun Library.favourite(phone: String, c: CloudChange, at: Long, lost: MutableList<CloudRow>) {
        val key = c.song!!.key
        val old = favourites[key]
        when {
            old == null -> if (c.on == true) {
                save(c.song!!)
                favourites[key] = Favourite(key, true, c.added!!, Field(at, phone, c.seq), phone, ++head)
            }
            old.field.by == phone && old.field.seq >= c.seq -> Unit
            wins(old.rev <= c.base || old.quiet == phone, old.field, phone, at) -> {
                old.on = c.on!!
                c.added?.let { old.added = it }
                old.field.set(at, phone, c.seq)
                old.quiet = phone
                old.rev = ++head
            }
            else -> lost += old.row(this)
        }
    }

    private fun Field.set(at: Long, by: String, seq: Long) { this.at = at; this.by = by; this.seq = seq }

    private fun Library.save(song: CloudSong) { songs.putIfAbsent(song.key, song) }

    private fun Library.tellAll(playlist: Playlist) {
        playlist.rev = ++head
        playlist.quiet = null
        tracksOf(playlist.id).forEach { it.rev = ++head; it.quiet = null }
    }

    private fun Playlist.row() = CloudRow(PLAYLIST, rev, maxOf(named.at, gone?.at ?: 0), id, name, created, deleted)
    private fun Track.row(library: Library) = CloudRow(TRACK, rev, maxOf(listed.at, placed.at), playlist, on = on, added = added, rank = rank, song = library.songs[song])
    private fun Favourite.row(library: Library) = CloudRow(FAVOURITE, rev, field.at, on = on, added = added, song = library.songs[song])

    // Settings and history (`20261224210000_settings_and_history_sync.sql`)

    private class Choice(var value: String, var stamp: Long)
    private class Plays(var song: CloudSong, var plays: Int, var last: Long, var rev: Long)
    private class Mark(var at: Long, var rev: Long)
    private class Played {
        var head = 0L
        val plays = TreeMap<String, HashMap<String, Plays>>()
        val marks = HashMap<String, Mark>()
    }

    private val choices = HashMap<String, TreeMap<String, Choice>>()
    private val played = HashMap<String, Played>()

    fun setting(user: String, name: String) = choices[user]?.get(name)?.value
    fun settingNames(user: String) = choices[user]?.keys.orEmpty().toSet()
    fun historyOf(user: String) = played[user]?.plays?.mapValues { (_, phones) -> phones.values.sumOf { it.plays } }.orEmpty()

    override suspend fun settings(token: String, phone: String, changes: List<CloudChoice>): Reply<CloudSettings> = lock.withLock {
        val mine = choices.getOrPut(token, ::TreeMap)
        changes.forEach { c ->
            val at = minOf(c.at, clock())
            val old = mine[c.name]
            when {
                old == null -> mine[c.name] = Choice(c.value, at)
                old.value != c.value && (old.stamp == c.base || at > old.stamp) -> { old.value = c.value; old.stamp = maxOf(at, old.stamp + 1) }
            }
        }
        Reply.Given(CloudSettings(mine.map { (name, it) -> CloudSetting(name, it.value, it.stamp) }))
    }

    override suspend fun history(token: String, phone: String, known: Long, forget: List<CloudForgotten>, plays: List<CloudPlays>): Reply<CloudHistory> = lock.withLock {
        val mine = played.getOrPut(token, ::Played)
        val behind = mine.marks.values.any { it.rev > known }
        forget.forEach { f ->
            val at = minOf(f.at, clock())
            if ((mine.marks[f.key]?.at ?: Long.MIN_VALUE) >= at) return@forEach
            mine.marks[f.key] = Mark(at, ++mine.head)
            mine.plays.filterKeys { f.key.isEmpty() || it == f.key }.values.forEach { phones ->
                phones.values.removeAll { it.last <= at }
                phones.values.forEach { it.plays = 1; it.rev = mine.head }
            }
            if (f.key.isEmpty()) mine.marks.entries.removeAll { (key, mark) -> key.isNotEmpty() && mark.at <= at }
        }
        if (!behind) {
            plays.forEach { p ->
                val at = minOf(p.last, clock())
                if (listOfNotNull(mine.marks[""], mine.marks[p.song.key]).any { it.at >= at }) return@forEach
                val phones = mine.plays.getOrPut(p.song.key, ::HashMap)
                val old = phones[phone]
                if (old == null) phones[phone] = Plays(p.song, p.plays, at, ++mine.head)
                else if (p.plays > old.plays || at > old.last) { old.plays = maxOf(old.plays, p.plays); old.last = maxOf(old.last, at); old.rev = ++mine.head }
            }
        }
        mine.plays.values.removeAll { it.isEmpty() }
        val kept = mine.plays.entries.sortedByDescending { (_, phones) -> phones.values.maxOf { it.last } }.take(500).mapTo(HashSet()) { it.key }
        mine.plays.keys.retainAll(kept)
        val rows = mine.plays.mapNotNull { (_, phones) ->
            val others = phones.filterKeys { it != phone }.values
            if (others.none { it.rev > known }) null else CloudPlays(others.maxBy { it.last }.song, others.sumOf { it.plays }, others.maxOf { it.last })
        }
        Reply.Given(CloudHistory(mine.head, behind, mine.marks.filter { it.value.rev > known }.map { (key, it) -> CloudForgotten(key, it.at) }, rows))
    }

    override suspend fun pull(token: String, phone: String, after: Long, most: Int): Reply<CloudPage> = lock.withLock {
        val library = libraries[token] ?: return Reply.Given(CloudPage(emptyList(), 0, 0, false))
        val rows = (
            library.favourites.values.filter { it.quiet != phone }.map { it.row(library) } +
                library.playlists.values.filter { it.quiet != phone }.map { it.row() } +
                library.tracks.values.filter { it.quiet != phone }.map { it.row(library) }
            ).filter { it.rev > after }.sortedBy { it.rev }.take(most)
        pulled += rows.size
        val more = rows.size >= most
        Reply.Given(CloudPage(rows, library.head, if (more) rows.last().rev else library.head, more))
    }
}
