package com.bibliotecayt.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DupLogicTest {
    private fun d(id: Long, vid: String, title: String, artist: String, dur: Long, size: Long, album: String? = null, at: Long = id) =
        DupItem(id, vid, title, artist, album, dur, size, at)

    @Test fun sameVideoTwiceIsOneGroup() {
        val g = findDuplicates(listOf(
            d(1, "abcdefghijk", "Money", "Pink Floyd", 382, 4_000_000),
            d(2, "abcdefghijk", "Money", "Pink Floyd", 382, 3_000_000),
            d(3, "zzzzzzzzzzz", "Otra", "X", 200, 3_000_000)
        ))
        assertEquals(1, g.size)
        assertEquals(setOf(1L, 2L), g[0].items.map { x -> x.id }.toSet())
        assertEquals(1L, g[0].keepId)                           // la de mayor calidad
        assertEquals(listOf(2L), g[0].others.map { x -> x.id })
    }

    @Test fun sameTitleArtistAndDurationIsGroupedEvenWithDifferentIds() {
        val g = findDuplicates(listOf(
            d(1, "aaaaaaaaaaa", "Money (Remastered)", "Pink Floyd", 382, 4_000_000),
            d(2, "bbbbbbbbbbb", "money", "Pink Floyd feat. Otro", 384, 4_000_000, album = "The Dark Side of the Moon")
        ))
        assertEquals(1, g.size)
        assertEquals(2L, g[0].keepId)                           // misma calidad: se queda la que tiene álbum
    }

    @Test fun liveVersionIsNotADuplicate() {
        val g = findDuplicates(listOf(
            d(1, "aaaaaaaaaaa", "Money", "Pink Floyd", 382, 4_000_000),
            d(2, "bbbbbbbbbbb", "Money", "Pink Floyd", 540, 5_000_000)
        ))
        assertTrue(g.isEmpty())
    }

    @Test fun differentSongsAreNotGrouped() {
        assertTrue(findDuplicates(listOf(d(1, "a", "A", "X", 100, 1_000_000), d(2, "b", "B", "X", 100, 1_000_000))).isEmpty())
        assertTrue(findDuplicates(emptyList()).isEmpty())
        assertTrue(findDuplicates(listOf(d(1, "a", "", "X", 100, 1_000_000), d(2, "b", "", "X", 100, 1_000_000))).isEmpty())
    }

    @Test fun keeperPrefersQualityThenAlbumThenOldest() {
        val hi = d(1, "a", "T", "A", 200, 5_000_000)
        val lo = d(2, "b", "T", "A", 200, 1_600_000, album = "Disco")
        assertEquals(1L, pickKeeper(listOf(lo, hi)).id)
        val a = d(3, "c", "T", "A", 200, 3_000_000, at = 50)
        val b = d(4, "d", "T", "A", 200, 3_000_000, at = 10)
        assertEquals(4L, pickKeeper(listOf(a, b)).id)
    }

    @Test fun biggestGroupsFirst() {
        val g = findDuplicates(listOf(
            d(1, "aaaaaaaaaaa", "Uno", "A", 100, 1_000_000), d(2, "aaaaaaaaaaa", "Uno", "A", 100, 1_000_000),
            d(3, "bbbbbbbbbbb", "Dos", "A", 100, 1_000_000), d(4, "bbbbbbbbbbb", "Dos", "A", 100, 1_000_000), d(5, "bbbbbbbbbbb", "Dos", "A", 100, 1_000_000)
        ))
        assertEquals(listOf(3, 2), g.map { x -> x.items.size })
    }
}
