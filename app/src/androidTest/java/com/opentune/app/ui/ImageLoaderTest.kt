package com.opentune.app.ui

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import coil3.ImageLoader
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.ImageResult
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.opentune.app.domain.repository.CoverAddresses
import com.opentune.app.ui.di.createImageLoader
import java.io.ByteArrayOutputStream
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The app's real image loader, with every request answered here instead of by the network. */
@RunWith(AndroidJUnit4::class)
class ImageLoaderTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val requests = AtomicInteger()
    private var status = 200
    private val images: ImageLoader = createImageLoader(context, OkHttpClient.Builder().addInterceptor(::answer).build())
    private val url = "https://covers.invalid/${UUID.randomUUID()}.png"

    @After
    fun tearDown() = images.shutdown()

    @Test
    fun aCoverIsDownloadedOnce() {
        val first = load() as SuccessResult
        assertEquals(Color.GREEN, first.image.toBitmap().getPixel(5, 5))
        images.memoryCache?.clear()
        assertTrue("from disk", load() is SuccessResult)
        assertEquals(1, requests.get())
    }

    @Test
    fun aSignedCoverIsKeptUnderItsOwnAddress() {
        var signature: String? = "one"
        val signing = object : CoverAddresses {
            override suspend fun resolve(url: String) = signature?.let { "https://server.invalid/cover?t=$it" }
        }
        val images = createImageLoader(context, OkHttpClient.Builder().addInterceptor(::answer).build(), signing)
        val cover = "opensubsonic-cover://abc/${UUID.randomUUID()}"
        fun load() = runBlocking { images.execute(ImageRequest.Builder(context).data(cover).allowHardware(false).build()) }
        assertTrue(load() is SuccessResult)
        images.memoryCache?.clear()
        signature = "two"
        assertTrue("another signature, the same cover", load() is SuccessResult)
        images.memoryCache?.clear()
        signature = null
        assertTrue("its server can't be reached", load() is SuccessResult)
        assertEquals(1, requests.get())
        images.shutdown()
    }

    @Test
    fun aRefusedCoverIsAFailure() {
        status = 404
        assertTrue(load() is ErrorResult)
    }

    @Test
    fun theCachesHaveTheirLimits() {
        assertEquals(25L * 1024 * 1024, images.memoryCache?.maxSize)
        assertEquals(64L * 1024 * 1024, images.diskCache?.maxSize)
    }

    private fun load(): ImageResult = runBlocking {
        images.execute(ImageRequest.Builder(context).data(url).allowHardware(false).build())
    }

    private fun answer(chain: Interceptor.Chain): Response {
        requests.incrementAndGet()
        val picture = Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GREEN) }
        val bytes = ByteArrayOutputStream().also { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        return Response.Builder()
            .request(chain.request())
            .protocol(Protocol.HTTP_1_1)
            .code(status)
            .message("test")
            .body(bytes.toResponseBody())
            .build()
    }
}
