package com.opentune.app.playback.library

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession.MediaItemsWithStartPosition
import androidx.media3.session.SessionError
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import com.opentune.app.playback.controller.await
import com.opentune.app.playback.player.toMediaItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

/**
 * Answers Media3's questions about the [tree] in [scope] (the service's, on its main thread; the
 * tree's reads leave it themselves). Who may ask is decided by the session callback.
 */
@OptIn(UnstableApi::class)
class LibraryAnswers(private val tree: LibraryTree, private val scope: CoroutineScope) {

    private var following: Job? = null

    fun root(): ListenableFuture<LibraryResult<MediaItem>> = answer { LibraryResult.ofItem(tree.root, null) }

    fun item(id: String): ListenableFuture<LibraryResult<MediaItem>> = answer {
        tree.item(id)?.let { LibraryResult.ofItem(it, null) } ?: LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
    }

    fun children(
        session: MediaLibrarySession,
        parent: String,
        page: Int,
        pageSize: Int,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
        follow(session)
        return answer {
            tree.children(parent)?.let { LibraryResult.ofItemList(it.page(page, pageSize), null) }
                ?: LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
        }
    }

    fun found(words: String, page: Int, pageSize: Int): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> =
        answer { LibraryResult.ofItemList(tree.search(words).page(page, pageSize), null) }

    /** Searches, and then hands the number found to [told]. */
    fun search(words: String, told: (Int) -> Unit): ListenableFuture<LibraryResult<Void>> {
        scope.launch { told(tree.search(words).size) }
        return answer { LibraryResult.ofVoid() }
    }

    /**
     * The songs for what a car chose ([item] has an id from the tree) or somebody said to it, once
     * [ready]. Fails, and changes nothing, when there is nothing to play.
     */
    fun songsFor(item: MediaItem, ready: ListenableFuture<*>): ListenableFuture<MediaItemsWithStartPosition> = answer {
        ready.await()
        val spoken = item.requestMetadata.searchQuery
        val from = (if (spoken != null) tree.playSpoken(spoken) else tree.play(item.mediaId))
            ?: throw UnsupportedOperationException("Nothing to play")
        MediaItemsWithStartPosition(from.songs.map { it.toMediaItem() }, from.start, C.TIME_UNSET)
    }

    /** Tells whoever shows a list when it changes. Nothing is watched until somebody has browsed. */
    private fun follow(session: MediaLibrarySession) {
        if (following != null) return
        following = scope.launch {
            tree.changes.catch { }.collect { list ->
                if (session.getSubscribedControllers(list).isNotEmpty()) session.notifyChildrenChanged(list, Int.MAX_VALUE, null)
            }
        }
    }

    private fun List<MediaItem>.page(page: Int, size: Int): List<MediaItem> =
        if (size >= this.size) takeIf { page == 0 }.orEmpty() else drop((page.toLong() * size).coerceAtMost(this.size.toLong()).toInt()).take(size)

    private fun <T> answer(work: suspend () -> T): ListenableFuture<T> {
        val result = SettableFuture.create<T>()
        scope.launch {
            try {
                result.set(work())
            } catch (e: Throwable) {
                result.setException(e)
                if (e is CancellationException) throw e
            }
        }.invokeOnCompletion { if (!result.isDone) result.cancel(false) }
        return result
    }
}
