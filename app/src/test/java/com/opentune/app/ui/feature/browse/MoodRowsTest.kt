package com.opentune.app.ui.feature.browse

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Explore's grid without holes. */
class MoodRowsTest {

    @Test
    fun `what does not fill a row comes last`() {
        assertEquals(listOf(2, 2, 2, 2, 2, 1), moodRows(11, 2))
        assertEquals(listOf(3, 3, 3, 2), moodRows(11, 3))
        assertEquals(listOf(1), moodRows(1, 4))
    }

    @Test
    fun `full rows stay as they are and nothing gives no rows`() {
        assertEquals(listOf(2, 2), moodRows(4, 2))
        assertEquals(emptyList<Int>(), moodRows(0, 2))
    }

    @Test
    fun `every mood has its place in the grid`() {
        for (columns in 2..6) for (count in 1..40) {
            val rows = moodRows(count, columns)
            assertEquals(count, rows.sum())
            assertTrue(rows.all { it in 1..columns } && rows.dropLast(1).all { it == columns })
        }
    }

    @Test
    fun `few genres take fewer rows`() {
        assertEquals(listOf(1, 1, 2, 3, 3), listOf(1, 3, 6, 7, 30).map(::genreRows))
    }
}
