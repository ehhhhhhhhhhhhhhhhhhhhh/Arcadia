package com.bibliotecayt

import com.bibliotecayt.data.*
import org.junit.Assert.assertEquals
import org.junit.Test

class FastScrollLogicTest {
    @Test fun fractionIsZeroAtTopAndOneAtBottom() {
        assertEquals(0f, fastScrollFraction(0, 200, 10), 0.0001f)
        assertEquals(1f, fastScrollFraction(190, 200, 10), 0.0001f)
        assertEquals(0.5f, fastScrollFraction(95, 200, 10), 0.0001f)
    }
    @Test fun shortListsHaveNoRange() {
        assertEquals(0f, fastScrollFraction(0, 8, 10), 0f)
        assertEquals(0f, fastScrollFraction(3, 0, 0), 0f)
    }
    @Test fun indexCoversTheWholeList() {
        assertEquals(0, fastScrollIndex(0f, 500))
        assertEquals(499, fastScrollIndex(1f, 500))
        assertEquals(250, fastScrollIndex(0.5f, 500))
        assertEquals(0, fastScrollIndex(-3f, 500))
        assertEquals(499, fastScrollIndex(7f, 500))
        assertEquals(0, fastScrollIndex(0.5f, 0))
    }
    @Test fun dragFractionIsClamped() {
        assertEquals(0f, fastScrollDragFraction(-20f, 400f), 0f)
        assertEquals(1f, fastScrollDragFraction(900f, 400f), 0f)
        assertEquals(0.25f, fastScrollDragFraction(100f, 400f), 0.0001f)
        assertEquals(0f, fastScrollDragFraction(100f, 0f), 0f)
    }
}
