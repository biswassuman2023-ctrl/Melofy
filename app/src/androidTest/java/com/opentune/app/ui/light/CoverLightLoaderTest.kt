package com.opentune.app.ui.light

import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.opentune.app.testing.FakeCovers
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CoverLightLoaderTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val covers = FakeCovers((0..9).associate { "cover$it" to Color.RED } + ("blue" to Color.BLUE))
    private val loader = CoverLightLoader(context, covers.loader(context), Dispatchers.Default)

    @Test
    fun aCoverGivesItsColoursAndASmallPicture() = runTest {
        val light = checkNotNull(loader.load("blue"))
        assertEquals(264f, light.colours.hue, 5f)
        assertEquals(160, light.picture.width)
        assertTrue("${light.brightest}", light.brightest < 0.5f)
    }

    @Test
    fun theLastCoversAreRemembered() = runTest {
        val first = loader.load("cover0")
        assertSame(first, loader.load("cover0"))
        (1..7).forEach { loader.load("cover$it") }
        assertSame("eight are kept", first, loader.load("cover0"))
        (2..9).forEach { loader.load("cover$it") }
        val before = covers.asked.size
        assertNotNull(loader.load("cover0"))
        assertEquals("the ninth pushes it out", before + 1, covers.asked.size)
    }

    @Test
    fun aMissingCoverGivesNoLightAndIsTriedAgainNextTime() = runTest {
        assertNull(loader.load("missing"))
        assertNull(loader.load("missing"))
        assertEquals(2, covers.asked.size)
    }
}
