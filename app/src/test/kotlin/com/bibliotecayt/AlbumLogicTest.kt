package com.bibliotecayt.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AlbumLogicTest {
    private fun loc(key: String, vid: String, title: String, dur: Long = 200, no: Int = 0, disc: Int = 0, added: Long = 0) =
        LocalSongRef(key, vid, title, dur, no, disc, added)
    private fun rem(vid: String, title: String, no: Int, dur: Long = 200) = AlbumTrackRef(vid, title, "Pink Floyd", dur, no)

    private val dsotm = listOf(
        rem("AAAAAAAAAA1", "Speak to Me", 1, 68), rem("AAAAAAAAAA2", "Breathe (In the Air)", 2, 169),
        rem("AAAAAAAAAA3", "On the Run", 3, 225), rem("AAAAAAAAAA4", "Time", 4, 413),
        rem("AAAAAAAAAA5", "The Great Gig in the Sky", 5, 283), rem("AAAAAAAAAA6", "Money", 6, 382)
    )

    @Test fun completesAlbumInRealOrder() {
        val have = listOf(loc("AAAAAAAAAA6", "AAAAAAAAAA6", "Money", 382, added = 5), loc("AAAAAAAAAA2", "AAAAAAAAAA2", "Breathe (In the Air)", 169, added = 9))
        val m = mergeAlbum(have, dsotm)
        assertEquals(6, m.rows.size)
        assertEquals(listOf(1, 2, 3, 4, 5, 6), m.rows.map { it.trackNo })
        assertEquals(listOf(false, true, false, false, false, true), m.rows.map { it.inLibrary })
        assertEquals(4, m.missingCount); assertEquals(2, m.inLibraryCount)
        assertEquals(68L + 169 + 225 + 413 + 283 + 382, m.totalSeconds)
    }

    @Test fun neverDuplicatesATrack() {
        val have = listOf(loc("a", "AAAAAAAAAA6", "Money", 382), loc("b", "ZZZZZZZZZZZ", "Money", 383))   // la misma canción dos veces
        val m = mergeAlbum(have, dsotm)
        assertEquals(1, m.rows.count { it.title == "Money" })
        assertEquals(1, m.duplicates.size)
        assertEquals(6, m.rows.size)
    }

    @Test fun matchesByTitleWhenIdDiffers() {
        val have = listOf(loc("x", "", "time", 410), loc("y", "", "BREATHE (in the air)", 170))
        val m = mergeAlbum(have, dsotm)
        assertEquals(2, m.inLibraryCount)
        assertEquals("x", m.rows[3].local?.key)
        assertEquals("y", m.rows[1].local?.key)
    }

    @Test fun differentSongsWithSameTitleAreNotConfused() {
        // otra "Money" de otra duración muy distinta (una versión de 20 s en vivo) no ocupa la pista del álbum
        val have = listOf(loc("live", "", "Money", 900))
        val m = mergeAlbum(have, dsotm)
        assertEquals(0, m.rows.count { it.local?.key == "live" && it.remote != null })
        assertTrue(m.rows.any { it.local?.key == "live" && it.remote == null })      // queda al final como extra
        assertEquals(7, m.rows.size)
    }

    @Test fun extrasGoAtTheEnd() {
        val have = listOf(loc("bonus", "", "Bonus Track Inedito", 300, no = 1))
        val m = mergeAlbum(have, dsotm)
        assertEquals("bonus", m.rows.last().local?.key)
        assertTrue(m.rows.last().trackNo > 6)
    }

    @Test fun localOnlyOrderUsesDiscTrackThenAdded() {
        val have = listOf(
            loc("d2t1", "", "C", no = 1, disc = 2), loc("d1t2", "", "B", no = 2, disc = 1), loc("d1t1", "", "A", no = 1, disc = 1),
            loc("n2", "", "Sin numero 2", added = 20), loc("n1", "", "Sin numero 1", added = 10)
        )
        val m = mergeAlbum(have, emptyList())
        assertEquals(listOf("d1t1", "d1t2", "d2t1", "n1", "n2"), m.rows.map { it.local!!.key })
    }

    @Test fun mergeIsStableAndLosesNothing() {
        val have = (1..6).map { loc("k$it", dsotm[it - 1].videoId, dsotm[it - 1].title, dsotm[it - 1].durationSec) } + loc("extra", "", "Otra", 100)
        val m = mergeAlbum(have, dsotm)
        val keys = m.rows.mapNotNull { it.local?.key }
        assertEquals(have.map { it.key }.toSet(), keys.toSet())
        assertEquals(keys.size, keys.toSet().size)
    }

    @Test fun albumListFilters() {
        data class A(val k: String, val fav: Boolean, val heard: Boolean)
        val l = listOf(A("1", false, false), A("2", true, false), A("3", false, true), A("4", true, true))
        val info = { a: A -> AlbumListItem(a.k, a.fav, a.heard) }
        assertEquals(listOf("1", "2", "3", "4"), filterAlbumList("library", l, info).map { it.k })
        assertEquals(listOf("2", "4"), filterAlbumList("favorites", l, info).map { it.k })
        assertEquals(listOf("2", "3", "4"), filterAlbumList("heard", l, info).map { it.k })
        assertEquals(listOf("2", "4", "1", "3"), filterAlbumList("favFirst", l, info).map { it.k })
        assertEquals(listOf("1", "2", "3", "4"), filterAlbumList("???", l, info).map { it.k })
    }

    @Test fun manualOrderKeepsEverything() {
        val items = listOf("a", "b", "c", "d", "e")
        val saved = encodeManualOrder(listOf("c", "ghost", "a"))
        assertEquals(listOf("c", "a", "b", "d", "e"), applyManualOrder(items, saved, { it }))
        assertEquals(items, applyManualOrder(items, "", { it }))
        // repetidos en lo guardado no duplican nada
        assertEquals(listOf("b", "a", "c", "d", "e"), applyManualOrder(items, encodeManualOrder(listOf("b", "a", "b")), { it }))
    }

    @Test fun albumKeyIgnoresAccentsAndCase() {
        assertEquals(albumKeyOf("Sigur Rós", "Ágætis Byrjun"), albumKeyOf("sigur ros", "agætis byrjun"))
        assertEquals(albumKeyOf("BEATLES", "Abbey Road"), albumKeyOf("beatles", "abbey road"))
        assertFalse(albumKeyOf("a", "b") == albumKeyOf("b", "a"))
    }

    @Test fun picksTheRightAlbumHit() {
        val hits = listOf(
            AlbumHit("The Dark Side of the Moon (Remastered)", "Pink Floyd", "MPREb_rem"),
            AlbumHit("The Dark Side of the Moon", "Pink Floyd", "MPREb_orig"),
            AlbumHit("The Dark Side of the Moon", "Tributo Banda", "MPREb_trib")
        )
        assertEquals("MPREb_orig", pickAlbumHit("The Dark Side Of The Moon", "Pink Floyd", hits)?.browseId)
        assertEquals("MPREb_trib", pickAlbumHit("The Dark Side of the Moon", "Tributo Banda", hits)?.browseId)
        assertEquals(null, pickAlbumHit("Animals", "Pink Floyd", hits))
        assertEquals(null, pickAlbumHit("The Dark Side of the Moon", "Otro Artista", hits))
        assertEquals("MPREb_orig", pickAlbumHit("the dark side of the moon", "", hits.drop(1))?.browseId)
        assertEquals(null, pickAlbumHit("", "x", hits))
    }

    @Test fun primaryArtistCutsCollaborations() {
        assertEquals("Bad Bunny", primaryArtist("Bad Bunny, Jhay Cortez"))
        assertEquals("Calle 13", primaryArtist("Calle 13 feat. Rubén Blades"))
        assertEquals("Simon & Garfunkel", primaryArtist("Simon & Garfunkel"))
        assertEquals("Soda Stereo", primaryArtist("Soda Stereo"))
        assertEquals("AC/DC", primaryArtist("AC/DC"))
        assertEquals("Pink Floyd", primaryArtist("  Pink Floyd; Otro "))
        assertEquals("", primaryArtist(""))
    }

    @Test fun cleanAlbumNameDropsEditions() {
        assertEquals("Abbey Road", cleanAlbumName("Abbey Road (Remastered 2009)"))
        assertEquals("Un Verano Sin Ti", cleanAlbumName("Un Verano Sin Ti [Deluxe Edition]"))
        assertEquals("Thriller", cleanAlbumName("Thriller - Remastered"))
        // si al limpiar no queda nada, se conserva el nombre original
        assertEquals("(Solo paréntesis)", cleanAlbumName("(Solo paréntesis)"))
    }

    @Test fun albumQueriesAreAtMostTwoAndDistinct() {
        assertEquals(listOf("Bad Bunny Un Verano Sin Ti", "Un Verano Sin Ti"), albumQueries("Un Verano Sin Ti", "Bad Bunny, Jhay Cortez"))
        assertEquals(listOf("Abbey Road"), albumQueries("Abbey Road", ""))
        assertEquals(2, albumQueries("Abbey Road (Remastered)", "The Beatles").size)
        assertEquals(emptyList<String>(), albumQueries("  ", "X"))
    }

    @Test fun pickAlbumHitAcceptsCollaborationTags() {
        val hits = listOf(AlbumHit("Un Verano Sin Ti", "Bad Bunny", "MPREb_uvst"))
        assertEquals("MPREb_uvst", pickAlbumHit("Un Verano Sin Ti", "Bad Bunny, Jhay Cortez", hits)?.browseId)
    }

    @Test fun shouldCompleteAlbumRules() {
        val now = 10_000_000_000L
        assertTrue(shouldCompleteAlbum("Abbey Road", false, null, now))
        assertFalse(shouldCompleteAlbum(null, false, null, now))
        assertFalse(shouldCompleteAlbum("  ", false, null, now))
        assertFalse(shouldCompleteAlbum("Abbey Road", true, null, now))
        assertFalse(shouldCompleteAlbum("Abbey Road", false, now - 3 * 24 * 3600_000L, now))
        assertTrue(shouldCompleteAlbum("Abbey Road", false, now - 8 * 24 * 3600_000L, now))
    }
}
