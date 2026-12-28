package com.bibliotecayt

import com.bibliotecayt.data.orderAfterShuffleOff
import org.junit.Assert.assertEquals
import org.junit.Test

class ShuffleLogicTest {
    private val orig = listOf("A", "B", "C", "D", "E", "F")

    @Test fun continuesFromTheCurrentSongThenWraps() {
        // suena D; en la cola mezclada quedaban F, A, E, C
        assertEquals(listOf("E", "F", "A", "C"), orderAfterShuffleOff(listOf("F", "A", "E", "C"), orig, "D"))
    }

    @Test fun unknownCurrentKeepsOriginalOrder() {
        assertEquals(listOf("B", "D", "E"), orderAfterShuffleOff(listOf("E", "B", "D"), orig, null))
    }

    @Test fun unknownItemsGoLastKeepingTheirOrder() {
        assertEquals(listOf("E", "A", "x", "y"), orderAfterShuffleOff(listOf("x", "A", "y", "E"), orig, "D"))
    }

    @Test fun trivialListsAreUntouched() {
        assertEquals(listOf("A"), orderAfterShuffleOff(listOf("A"), orig, "D"))
        assertEquals(emptyList<String>(), orderAfterShuffleOff(emptyList(), orig, "D"))
    }
}
