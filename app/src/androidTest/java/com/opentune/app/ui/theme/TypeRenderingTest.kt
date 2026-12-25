package com.opentune.app.ui.theme

import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextPainter
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.opentune.app.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** How Melofy's type really comes out on this version of Android. */
@RunWith(AndroidJUnit4::class)
class TypeRenderingTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val measurer = TextMeasurer(
        createFontFamilyResolver(context),
        Density(context.resources.displayMetrics.density, fontScale = 1f),
        LayoutDirection.Ltr,
    )

    private val styles = mapOf(
        "hero" to OpenTuneType.Hero,
        "title" to OpenTuneType.Title,
        "greeting" to OpenTuneType.Greeting,
        "tab" to OpenTuneType.Tab,
        "shelf" to OpenTuneType.Shelf,
        "message" to OpenTuneType.Message,
        "lyric" to OpenTuneType.Lyric,
        "section" to OpenTuneType.Section,
        "song" to OpenTuneType.Song,
        "body" to OpenTuneType.Body,
        "artist" to OpenTuneType.Artist,
        "label" to OpenTuneType.Label,
    )

    @Test
    fun interReplacesThePhonesFont() {
        styles.forEach { (name, style) ->
            val inter = measure(LONG, style).size.width
            val phone = measure(LONG, style.copy(fontFamily = FontFamily.Default)).size.width
            assertTrue("$name is still in the phone's font", inter != phone)
        }
    }

    @Test
    fun theFontsWeightAndOpticalSizeAreApplied() {
        fun widthOf(weight: Int, drawnFor: Float) = measure(LATIN, styleWith(weight, drawnFor)).size.width

        assertTrue("optical size has no effect", widthOf(500, 14f) > widthOf(500, 32f) * 1.02f)
        assertTrue("weight has no effect", widthOf(900, 14f) > widthOf(200, 14f) * 1.05f)
    }

    @Test
    fun digitsInLabelsShareOneWidth() {
        val widths = ('0'..'9').map { measure("$it$it:$it$it", OpenTuneType.Label).size.width }
        assertEquals("$widths", 1, widths.distinct().size)
    }

    @Test
    fun noScriptIsCutOffByItsLine() {
        val cutOff = mutableListOf<String>()
        styles.forEach { (styleName, style) ->
            SCRIPTS.forEach { (script, text) ->
                val layout = measure(text, style.forText(text))
                val (above, below) = inkOutside(layout)
                if (above > 0 || below > 0) cutOff += "$script in $styleName: $above px above, $below px below"
            }
        }
        assertEquals("", cutOff.joinToString("\n"))
    }

    private fun measure(text: String, style: TextStyle) =
        measurer.measure(text, style.copy(color = Color.Black), maxLines = 1, softWrap = false)

    @OptIn(ExperimentalTextApi::class)
    private fun styleWith(weight: Int, drawnFor: Float) = TextStyle(
        fontSize = 40.sp,
        fontFamily = FontFamily(
            Font(
                R.font.inter,
                variationSettings = FontVariation.Settings(
                    FontVariation.weight(weight),
                    FontVariation.Setting("opsz", drawnFor),
                ),
            ),
        ),
    )

    /** How many pixels of the drawn text lie above and below its line. */
    private fun inkOutside(layout: TextLayoutResult): Pair<Int, Int> {
        val margin = layout.size.height
        val image = ImageBitmap(layout.size.width + 2 * margin, layout.size.height + 2 * margin)
        val canvas = Canvas(image)
        canvas.translate(margin.toFloat(), margin.toFloat())
        TextPainter.paint(canvas, layout)
        val pixels = image.toPixelMap()
        val inked = (0 until image.height).filter { y -> (0 until image.width).any { x -> pixels[x, y].alpha > 0.1f } }
        assertTrue("nothing was drawn", inked.isNotEmpty())
        val above = (margin - inked.first()).coerceAtLeast(0)
        val below = (inked.last() + 1 - margin - layout.size.height).coerceAtLeast(0)
        return above to below
    }

    private companion object {
        const val LATIN = "Stay for the Light"
        /** Long enough that two fonts can't come out equally wide by chance. */
        val LONG = LATIN.repeat(5)
        val SCRIPTS = mapOf(
            "Latin" to "Stay for the Light, gjpqy",
            "accented Latin" to "Éclair Ångström Ñandú Çağrı",
            "Hindi" to "तुम ही हो कृष्णा दर्शन र्कि",
            "Arabic" to "أُغنيةُ الحُبِّ إلى",
            "Urdu" to "تُم ہی ہو ٹھیک ہے",
            "Thai" to "ปั่นป่วนที่นี้ก็ดี",
            "Tamil" to "கண்ணே கலைமானே",
            "Bengali" to "আমি বাংলায় গান গাই",
            "Vietnamese" to "Nơi này có ẤỒỆ anh",
            "Japanese" to "千本桜 夜ニ紛レ",
            "Korean" to "봄날 벚꽃 엔딩",
            "Russian" to "Группа крови Ёй",
        )
    }
}
