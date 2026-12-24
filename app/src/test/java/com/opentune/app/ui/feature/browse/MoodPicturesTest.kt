package com.opentune.app.ui.feature.browse

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.opentune.app.domain.model.Artwork
import com.opentune.app.domain.model.BrowseShelf
import com.opentune.app.domain.model.CollectionCard
import com.opentune.app.domain.model.CollectionKind
import com.opentune.app.domain.model.CollectionRef
import com.opentune.app.domain.model.MoodCategory
import com.opentune.app.domain.model.MoodGroup
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.testing.FakeBrowse
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Each mood's photograph comes from its own page, and its card keeps its name readable. */
class MoodPicturesTest {
    private val browse = FakeBrowse()
    private val pictures = MoodPictures(browse)

    @Test
    fun `each mood takes a cover from its own page, and genres are not asked about`() = runTest {
        val moods = listOf(mood("Chill"), mood("Focus"), mood("Jazz", MoodGroup.GENRE))
        page("Chill", null, "a")
        page("Focus", "b")
        assertEquals(mapOf(ref("Chill") to "a", ref("Focus") to "b"), pictures.of(moods).last())
        assertEquals(2, browse.asked.size)
    }

    @Test
    fun `moods that share a playlist show different covers when they can`() {
        assertEquals("b", moodPicture(listOf(shelf("a", "b")), taken = listOf("a")))
        assertEquals("a", moodPicture(listOf(shelf("a")), taken = listOf("a")))
        assertNull(moodPicture(listOf(shelf(null)), taken = emptyList()))
    }

    @Test
    fun `a page that fails leaves only its own mood without one, and is asked again next time`() = runTest {
        val moods = listOf(mood("Chill"), mood("Focus"))
        page("Focus", "b")
        assertEquals(mapOf(ref("Focus") to "b"), pictures.of(moods).last())
        page("Chill", "a")
        val later = pictures.of(moods).toList()
        assertEquals(mapOf(ref("Focus") to "b"), later.first())
        assertEquals(setOf("a", "b"), later.last().values.toSet())
        assertEquals(3, browse.asked.size)
    }

    @Test
    fun `white reads on the panel behind the name in every colour`() {
        val colours = (0 until 360 step 5).map { Color.hsv(it.toFloat(), 0.9f, 1f) } + Color.Gray + Color.White + Color.Black
        for (colour in colours) {
            val top = moodTintOf(java.lang.Integer.toUnsignedLong(argb(colour)), "Chill").panelTop
            assertTrue("$colour", 1.05f / (top.luminance() + 0.05f) >= 4.5f)
        }
    }

    private fun argb(c: Color) = (0xFF shl 24) or ((c.red * 255).toInt() shl 16) or ((c.green * 255).toInt() shl 8) or (c.blue * 255).toInt()
    private fun ref(name: String) = CollectionRef(ProviderId("test"), name)
    private fun mood(name: String, group: MoodGroup = MoodGroup.MOOD) = MoodCategory(ref(name), name, group, null)
    private fun page(name: String, vararg covers: String?) { browse.moodPages[ref(name)] = listOf(shelf(*covers)) }
    private fun shelf(vararg covers: String?) = BrowseShelf(
        "Shelf",
        covers.mapIndexed { i, url -> CollectionCard(ref("p$i"), CollectionKind.PLAYLIST, "Playlist $i", null, url?.let(::Artwork)) },
    )
}
