package com.opentune.app.ui.light

import android.content.Context
import android.graphics.Bitmap
import android.media.ThumbnailUtils
import androidx.compose.ui.graphics.asImageBitmap
import coil3.ImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.opentune.app.core.common.dispatcher.DefaultDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/** Turns a cover's address into its [CoverLight]. */
fun interface CoverLightSource {
    /** Null when the cover can't be loaded. Never throws, except for cancellation. */
    suspend fun load(url: String): CoverLight?
}

/** Loads covers through the app's image loader and keeps the light of the last few. */
@Singleton
class CoverLightLoader @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val images: ImageLoader,
    @param:DefaultDispatcher private val dispatcher: CoroutineDispatcher,
) : CoverLightSource {

    private val recent = RecentItems<String, CoverLight>(KEPT)

    override suspend fun load(url: String): CoverLight? =
        recent[url] ?: fetch(url)?.let { cover ->
            withContext(dispatcher) { lightOf(cover) }.also { recent[url] = it }
        }

    private suspend fun fetch(url: String): Bitmap? {
        val request = ImageRequest.Builder(context)
            .data(url)
            .size(PICTURE_SIZE)
            .allowHardware(false) // its pixels are read
            .build()
        return (images.execute(request) as? SuccessResult)?.image?.toBitmap()
    }

    private companion object {
        const val KEPT = 8
    }
}

/** The light of one cover. Takes some milliseconds, so not for the main thread. */
internal fun lightOf(cover: Bitmap): CoverLight {
    val square = ThumbnailUtils.extractThumbnail(cover, PICTURE_SIZE, PICTURE_SIZE)
    val pixels = IntArray(PICTURE_SIZE * PICTURE_SIZE)
    square.getPixels(pixels, 0, PICTURE_SIZE, 0, 0, PICTURE_SIZE, PICTURE_SIZE)
    val sample = IntArray(pixels.size / SAMPLE_EVERY) { pixels[it * SAMPLE_EVERY] }
    val blurred = blurCover(pixels, PICTURE_SIZE)
    val picture = Bitmap.createBitmap(blurred.pixels, PICTURE_SIZE, PICTURE_SIZE, Bitmap.Config.ARGB_8888)
    return CoverLight(
        colours = pickCoverColours(sample),
        picture = picture.asImageBitmap(),
        brightest = blurred.brightest,
        darkest = blurred.darkest,
    )
}

private const val PICTURE_SIZE = 160

/** Odd, so the sample isn't one column of the picture. */
private const val SAMPLE_EVERY = 3
