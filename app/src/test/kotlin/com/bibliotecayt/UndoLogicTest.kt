package com.bibliotecayt

import com.bibliotecayt.data.removedSongsMessage
import org.junit.Assert.assertEquals
import org.junit.Test

class UndoLogicTest {
    @Test fun messagesReadNaturally() {
        assertEquals("Se quitó 1 canción de «Rock»", removedSongsMessage(1, "Rock"))
        assertEquals("Se quitaron 3 canciones de «Rock»", removedSongsMessage(3, "Rock"))
        assertEquals("Se quitó 1 canción", removedSongsMessage(1, null))
        assertEquals("Se quitaron 2 canciones", removedSongsMessage(2, null))
        assertEquals("", removedSongsMessage(0, "x"))
    }
}
