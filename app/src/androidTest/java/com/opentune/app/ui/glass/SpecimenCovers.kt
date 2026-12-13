package com.opentune.app.ui.glass

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import com.opentune.app.ui.light.CoverLight
import com.opentune.app.ui.light.lightOf
import java.io.File

/** Covers for looking at: pictures put in the app's `files/covers/` by hand, or ones drawn here. */
class SpecimenCovers(private val context: Context) {
    private val files: List<File> =
        File(context.filesDir, "covers").listFiles()?.sortedBy { it.name }?.ifEmpty { null } ?: DRAWN.indices.map(::draw)

    val songs: List<SpecimenSong> = files.mapIndexed { index, file ->
        val (title, artist) = NAMES[index % NAMES.size]
        SpecimenSong(title, artist, "file://${file.path}")
    } + SpecimenSong("Quiet Hours", "Maren Vale", cover = null)

    fun light(index: Int): CoverLight = lightOf(BitmapFactory.decodeFile(files[index].path))

    private fun draw(index: Int): File {
        val (top, bottom) = DRAWN[index]
        val cover = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val paint = Paint().apply {
            shader = LinearGradient(0f, 0f, SIZE / 2f, SIZE.toFloat(), top, bottom, Shader.TileMode.CLAMP)
        }
        Canvas(cover).run {
            drawPaint(paint)
            drawCircle(SIZE * 0.7f, SIZE * 0.35f, SIZE * 0.2f, Paint().apply { color = Color.WHITE })
        }
        return File(context.cacheDir, "cover$index.png").apply {
            outputStream().use { cover.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    private companion object {
        const val SIZE = 544
        val DRAWN = listOf(
            Color.rgb(20, 30, 120) to Color.rgb(240, 110, 30),
            Color.rgb(200, 30, 60) to Color.rgb(40, 10, 60),
            Color.rgb(240, 240, 235) to Color.rgb(120, 200, 170),
            Color.rgb(30, 30, 30) to Color.rgb(90, 90, 90),
        )
        val NAMES = listOf(
            "Night Bus Home" to "Low Signal",
            "Slow Desert" to "Idris",
            "Undertow" to "Harbour Lights",
            "千本桜" to "黒うさP",
            "Stay for the Light" to "Anna Wren",
        )
    }
}
