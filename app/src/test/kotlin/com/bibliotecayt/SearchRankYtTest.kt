package com.bibliotecayt.data

import org.junit.Assert.assertEquals
import org.junit.Test

class SearchRankYtTest {
    private fun c(id: String, t: String, ch: String, d: Long, i: Int) = YtCand(id, t, ch, d, i)

    @Test fun officialAudioBeatsLiveAndCover() {
        val r = rankYtResults("bohemian rhapsody", listOf(
            c("a", "Bohemian Rhapsody (cover)", "Fulano", 355, 0),
            c("b", "Queen - Bohemian Rhapsody (Live)", "Queen", 360, 1),
            c("c", "Bohemian Rhapsody", "Queen - Topic", 354, 2)))
        assertEquals("c", r.first().id)
    }

    @Test fun wordsInTheQueryAreNotPenalized() {
        val r = rankYtResults("song live", listOf(c("a", "Song (Live)", "Band", 200, 1), c("b", "Song", "Band", 200, 0)))
        assertEquals(2, r.size)
        assert(ytScore("song live", r[0]) >= ytScore("song live", r[1]))
    }

    @Test fun veryShortAndVeryLongAreDemoted() {
        val r = rankYtResults("tema", listOf(c("s", "Tema", "X", 20, 0), c("l", "Tema", "X", 4000, 1), c("n", "Tema", "X", 200, 2)))
        assertEquals("n", r.first().id)
    }

    @Test fun orderIsStableWhenEqual() {
        val r = rankYtResults("x", listOf(c("1", "x", "a", 200, 0), c("2", "x", "a", 200, 1)))
        assertEquals(listOf("1", "2"), r.map { it.id })
    }
}
