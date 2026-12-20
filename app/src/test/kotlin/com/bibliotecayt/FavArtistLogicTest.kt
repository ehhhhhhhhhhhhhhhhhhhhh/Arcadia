package com.bibliotecayt

import com.bibliotecayt.data.*
import org.junit.Assert.*
import org.junit.Test

class FavArtistLogicTest {
    private val a = FavArtist("queen", "Queen", "UC123", "https://x/y.jpg", 5L)

    @Test fun roundTrip() {
        val m = mapOf(a.ref to a, "x" to FavArtist("x", "X\tTab", null, null, 0L))
        val back = decodeFavArtists(encodeFavArtists(m.values))
        assertEquals(2, back.size)
        assertEquals("UC123", back["queen"]!!.browseId)
        assertNull(back["x"]!!.thumb)
        assertEquals("X Tab", back["x"]!!.name)
    }

    @Test fun badLinesIgnored() {
        assertTrue(decodeFavArtists("basura\n\t\t\t\t\n").isEmpty())
    }

    @Test fun toggleDoesNotMutateInput() {
        val empty = emptyMap<String, FavArtist>()
        val one = toggleFavArtist(empty, a)
        assertTrue(empty.isEmpty()); assertEquals(1, one.size)
        assertTrue(toggleFavArtist(one, a).isEmpty())
    }

    @Test fun followAndFavoriteAreIndependent() {
        val refs = libraryArtistRefs(listOf("a"), listOf("b"), listOf("c", "b"))
        assertEquals(listOf("a", "b", "c"), refs.toList())
        // un favorito no es «seguido» ni al revés
        assertEquals(12, artistBoost("c", setOf("b"), setOf("c")))
        assertEquals(5, artistBoost("b", setOf("b"), setOf("c")))
        assertEquals(0, artistBoost("z", setOf("b"), setOf("c")))
    }
}
