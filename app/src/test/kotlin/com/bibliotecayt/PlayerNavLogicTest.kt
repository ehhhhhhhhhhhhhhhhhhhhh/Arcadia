package com.bibliotecayt

import com.bibliotecayt.data.*
import org.junit.Assert.*
import org.junit.Test

class PlayerNavLogicTest {
    private val norm = { s: String -> s.trim().lowercase() }

    @Test fun candidatesFullThenFirst() {
        assertEquals(listOf("Bad Bunny"), artistCandidates("Bad Bunny"))
        assertEquals(listOf("Bad Bunny, Jhay Cortez", "Bad Bunny"), artistCandidates("Bad Bunny, Jhay Cortez"))
        assertEquals(listOf("A & B", "A"), artistCandidates("A & B"))
        assertEquals(listOf("Dua Lipa feat. Elton John", "Dua Lipa"), artistCandidates("Dua Lipa feat. Elton John"))
        assertEquals(listOf("A / B, C", "A"), artistCandidates("A / B, C"))      // gana el primer separador que aparece
        assertTrue(artistCandidates("   ").isEmpty())
    }

    @Test fun separatorsInsideNamesAreKeptWhenNoSpaces() {
        assertEquals(listOf("AC/DC"), artistCandidates("AC/DC"))
        assertEquals(listOf("Simon&Garfunkel"), artistCandidates("Simon&Garfunkel"))
    }

    @Test fun artistMatchPrefersFullName() {
        val keys = setOf("bad bunny, jhay cortez", "bad bunny")
        assertEquals("bad bunny, jhay cortez", matchArtistKey(keys, "Bad Bunny, Jhay Cortez", norm))
        assertEquals("bad bunny", matchArtistKey(setOf("bad bunny"), "Bad Bunny, Jhay Cortez", norm))
        assertNull(matchArtistKey(setOf("otro"), "Bad Bunny", norm))
    }

    @Test fun albumMatch() {
        val keys = setOf("bad bunny\u0001un verano sin ti")
        assertEquals("bad bunny\u0001un verano sin ti", matchAlbumKey(keys, "Bad Bunny, Chencho", "Un Verano Sin Ti", norm))
        assertNull(matchAlbumKey(keys, "Bad Bunny", "", norm))
        assertNull(matchAlbumKey(keys, "Otro", "Un Verano Sin Ti", norm))
    }
}
