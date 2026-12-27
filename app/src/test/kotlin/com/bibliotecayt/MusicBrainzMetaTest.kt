package com.bibliotecayt.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MusicBrainzMetaTest {
    @Test fun prettyGenreCapitalizes() {
        assertEquals("Hip Hop", prettyGenre("hip hop"))
        assertEquals("Drum And Bass", prettyGenre(" drum and bass "))
        assertEquals("Synth-Pop", prettyGenre("synth-pop"))
        assertNull(prettyGenre("  ")); assertNull(prettyGenre(null))
    }

    @Test fun candidatesTakeYearFromFirstReleaseDateAndSkipJunk() {
        val rows = listOf(
            mapOf("title" to "Bohemian Rhapsody", "artist" to "Queen", "album" to "A Night at the Opera", "date" to "1975-10-31", "genre" to "rock", "lengthMs" to 354000L),
            mapOf("title" to "", "artist" to "Queen"),
            mapOf("title" to "X", "artist" to "Y", "date" to "", "genre" to null)
        )
        val c = musicBrainzCandidates(rows)
        assertEquals(2, c.size)
        assertEquals(1975, c[0].year); assertEquals("Rock", c[0].genre); assertEquals(354L, c[0].durationSec)
        assertEquals(0, c[1].year); assertNull(c[1].genre)
    }

    @Test fun pickBestUsesMusicBrainzCandidate() {
        val best = pickBest("Bohemian Rhapsody", "Queen", 355, musicBrainzCandidates(listOf(
            mapOf("title" to "Bohemian Rhapsody", "artist" to "Queen", "date" to "1975-10-31", "genre" to "rock", "lengthMs" to 354000L))))
        assertEquals(1975, best?.year); assertEquals("Rock", best?.genre)
    }
}
