package com.opentune.app.testing

import android.content.Context
import android.graphics.Bitmap
import coil3.ImageLoader
import coil3.asImage
import coil3.decode.DataSource
import coil3.intercept.Interceptor
import coil3.request.ErrorResult
import coil3.request.ImageResult
import coil3.request.SuccessResult
import java.io.IOException

/** Answers for covers: one flat colour per address, or a failure for any other. Downloads nothing. */
class FakeCovers(private val colors: Map<String, Int>) : Interceptor {
    val asked = mutableListOf<String>()

    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val request = chain.request
        val url = request.data as String
        synchronized(asked) { asked += url }
        val color = colors[url] ?: return ErrorResult(null, request, IOException("no cover at $url"))
        val cover = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
        return SuccessResult(cover.asImage(), request, DataSource.NETWORK)
    }

    fun loader(context: Context): ImageLoader =
        ImageLoader.Builder(context).components { add(this@FakeCovers) }.build()

    private companion object {
        const val SIZE = 200
    }
}
