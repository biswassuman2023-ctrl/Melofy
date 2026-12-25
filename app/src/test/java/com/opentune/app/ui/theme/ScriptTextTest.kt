package com.opentune.app.ui.theme

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScriptTextTest {

    @Test
    fun `latin titles keep melofy's font`() {
        listOf("Stay for the Light", "Beyoncé", "Sigur Rós", "Łódź", "Ağrı", "1999", "", "!!!", "Song 2 🎵", "❤️ Love")
            .forEach { assertFalse(it, needsSystemFont(it)) }
    }

    @Test
    fun `other scripts use the phone's font`() {
        listOf("तुम ही हो", "أغنية", "千本桜", "봄날", "Кино", "Ελλάδα", "ฝัน", "தமிழ்", "Love Story (तुम)")
            .forEach { assertTrue(it, needsSystemFont(it)) }
    }

    @Test
    fun `vietnamese and separate accents use the phone's font`() {
        listOf("Nơi này có anh", "Tiếng Việt", "e\u0301clair").forEach { assertTrue(it, needsSystemFont(it)) }
    }

    @Test
    fun `other scripts get no tightening and taller lines`() {
        val style = OpenTuneType.Hero.forText("तुम ही हो")

        assertEquals(FontFamily.Default, style.fontFamily)
        assertEquals(0.sp, style.letterSpacing)
        assertEquals(OpenTuneType.Hero.fontSize.value * 1.5f, style.lineHeight.value, 0.01f)
        assertEquals(OpenTuneType.Hero.fontSize, style.fontSize)
        assertEquals(OpenTuneType.Hero.fontWeight, style.fontWeight)
    }

    @Test
    fun `lines that are already tall enough stay as they are`() {
        assertEquals(30.sp, OpenTuneType.Body.copy(lineHeight = 30.sp).forText("हिन्दी").lineHeight)
    }

    @Test
    fun `latin titles keep their style and any title sets its own direction`() {
        val style = OpenTuneType.Hero.forText("Undertow")

        assertEquals(OpenTuneType.Hero.fontFamily, style.fontFamily)
        assertEquals(OpenTuneType.Hero.letterSpacing, style.letterSpacing)
        assertEquals(OpenTuneType.Hero.lineHeight, style.lineHeight)
        assertEquals(TextDirection.Content, style.textDirection)
        assertEquals(TextDirection.Content, OpenTuneType.Hero.forText("أغنية").textDirection)
    }
}
