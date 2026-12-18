package com.opentune.app.ui.light

import android.content.Context
import coil3.ImageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.size.Size
import com.opentune.app.domain.repository.CoverKeeper
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Keeps covers in the app's own image cache, the one every cover is shown from, under the same
 * address, so a cover kept here is found there with no connection. Only the disk is filled: the
 * memory cache is left to what is on screen, and each picture is decoded small.
 */
@Singleton
class CoilCoverKeeper @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val images: ImageLoader,
) : CoverKeeper {
    override fun keep(urls: List<String>) {
        urls.distinct().forEach { url ->
            images.enqueue(
                ImageRequest.Builder(context)
                    .data(url)
                    .memoryCachePolicy(CachePolicy.DISABLED)
                    .size(Size(KEPT_SIDE, KEPT_SIDE))
                    .build(),
            )
        }
    }

    private companion object {
        const val KEPT_SIDE = 64
    }
}
