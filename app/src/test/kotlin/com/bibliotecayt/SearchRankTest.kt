package com.bibliotecayt.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchRankTest {
    private fun r(id: String, title: String, artist: String, album: String? = null) = Remote(id, title, artist, album, 200, "")

    @Test fun exactTitleBeatsLooseMatchesEvenIfLooseOnesComeFirst() {
        val songs = listOf(r("a1", "Money Money Money", "ABBA"), r("a2", "Money", "Pink Floyd", "The Dark Side of the Moon"))
        assertEquals("a2", orderResults("money", songs, null).first().id)
    }

    @Test fun popularityOrderBreaksTiesBetweenSameTitle() {
        val songs = listOf(r("pf", "Money", "Pink Floyd"), r("cb", "Money", "Cardi B"), r("ot", "Money", "Otro"))
        assertEquals(listOf("pf", "cb", "ot"), orderResults("money", songs, null).map { it.id })
    }

    @Test fun yourArtistsGetAPush() {
        val songs = listOf(r("pf", "Money", "Pink Floyd"), r("cb", "Money", "Cardi B"), r("ot", "Money", "Otro"), r("zz", "Money", "Mi Artista"))
        val out = orderResults("money", songs, null, setOf(norm("Mi Artista"))).map { it.id }
        assertTrue(out.indexOf("zz") < out.indexOf("ot"))      // pasa a los que estaban atrás
        assertEquals("pf", out.first())                          // pero no al primero, que es mucho más popular
    }

    @Test fun biasCannotPromoteAWeakMatchOverAnExactOne() {
        val songs = listOf(r("x", "Dinero Facil", "Mi Artista"), r("pf", "Money", "Pink Floyd"))
        assertEquals("pf", orderResults("money", songs, null, setOf(norm("Mi Artista"))).first().id)
    }

    @Test fun versionsGoLastWhenOfficialExists() {
        val songs = listOf(r("lv", "Money (Live)", "Pink Floyd"), r("of", "Money", "Pink Floyd"))
        assertEquals(listOf("of", "lv"), orderResults("money", songs, null).map { it.id })
        assertEquals("lv", orderResults("money live", listOf(r("of", "Money", "Pink Floyd"), r("lv", "Money (Live)", "Pink Floyd")), null).first().id)
    }

    @Test fun albumTracksComeFirstInAlbumOrder() {
        val album = listOf(r("t1", "Speak to Me", "Pink Floyd"), r("t2", "Breathe", "Pink Floyd"))
        val songs = listOf(r("x", "Breathe (Reprise)", "Otro"), r("t2", "Breathe", "Pink Floyd"))
        assertEquals(listOf("t1", "t2", "x"), orderResults("dark side", songs, album).map { it.id })
    }

    @Test fun rankBonusShape() {
        assertEquals(12.0, rankBonus(0), 0.0); assertEquals(0.0, rankBonus(8), 0.0); assertEquals(0.0, rankBonus(50), 0.0)
        assertTrue(rankBonus(1) > rankBonus(2))
    }

    @Test fun albumCardsOnlyWhenRelevant() {
        val hits = listOf(AlbumHit("Abbey Road", "The Beatles", "b1"), AlbumHit("Abbey Road (Remastered)", "The Beatles", "b2"), AlbumHit("Cualquier Otra Cosa", "Nadie", "b3"))
        val best = bestAlbumMatch("abbey road", hits)
        val out = relevantAlbums("abbey road", hits, best)
        assertEquals("b1", out.first().browseId)
        assertTrue(out.none { it.browseId == "b3" })
        assertEquals(emptyList<AlbumHit>(), relevantAlbums("x", hits, null))
    }

    @Test fun artistCardsOnlyWhenNamedLikeTheQuery() {
        val hits = listOf(ArtistHit("Pink Floyd", "UC1", ""), ArtistHit("Money Man", "UC2", ""), ArtistHit("Pink Martini", "UC3", ""))
        assertEquals(listOf("UC1"), relevantArtists("pink floyd", hits).map { it.browseId })
        assertEquals(emptyList<ArtistHit>(), relevantArtists("money", listOf(ArtistHit("Pink Floyd", "UC1", ""))))
        assertEquals(listOf("UC1"), relevantArtists("pink floyd money", hits).map { it.browseId })
    }
}
