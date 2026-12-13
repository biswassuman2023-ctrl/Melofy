package com.opentune.app.ui.light

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RecentItemsTest {

    @Test
    fun `the items used longest ago are dropped first`() {
        val items = RecentItems<String, Int>(limit = 2)
        items["a"] = 1
        items["b"] = 2
        items["a"] // used again, so b is now the oldest
        items["c"] = 3
        assertEquals(1, items["a"])
        assertNull(items["b"])
        assertEquals(3, items["c"])
    }
}
