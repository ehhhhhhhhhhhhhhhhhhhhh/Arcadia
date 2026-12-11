package com.bibliotecayt.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArtistLogicTest {
    private fun r(id: String, title: String, artist: String, album: String? = null) = Remote(id, title, artist, album, 200, "")
    private fun rel(id: String, name: String, year: Int, artist: String = "") = ArtistRelease(id, name, year, "Álbum", "", artist)
    private val none: (Remote) -> Boolean = { false }

    // ---- claves
    @Test fun remoteKeyRoundTripsEvenWithColonsInTheName() {
        val k = remoteArtistKey("AC/DC: Live", "UC123")
        assertEquals(ArtistRef("AC/DC: Live", "UC123"), parseArtistKey(k))
        assertTrue(parseArtistKey(k).isRemote)
    }

    @Test fun plainKeysAreLibraryArtists() {
        assertEquals(ArtistRef("pink floyd", null), parseArtistKey("pink floyd"))
        assertFalse(parseArtistKey("pink floyd").isRemote)
        assertEquals(ArtistRef("ya:", null), parseArtistKey("ya:"))              // clave rota: no se rompe
        assertEquals(ArtistRef("ya:abc:", null), parseArtistKey("ya:abc:"))
    }

    // ---- nombres
    @Test fun collaborationsCountForEachArtist() {
        assertTrue(isByArtist("Bad Bunny, Drake", "Drake"))
        assertTrue(isByArtist("Shakira feat. Maluma", "Maluma"))
        assertTrue(isByArtist("Coldplay x BTS", "BTS"))
        assertTrue(isByArtist("Charly García y Pedro Aznar", "Pedro Aznar"))
        assertFalse(isByArtist("Bad Bunny, Drake", "Daddy Yankee"))
    }

    @Test fun namesWithAmpersandStillMatchWhole() {
        assertTrue(isByArtist("Simon & Garfunkel", "Simon & Garfunkel"))
        assertTrue(isByArtist("Simon & Garfunkel", "Simon"))      // y también por separado
        assertFalse(isByArtist("Pink Floyd Tribute Band", "Pink Floyd"))
    }

    @Test fun accentsAndCaseDoNotMatter() {
        assertTrue(isByArtist("CAFÉ TACVBA", "cafe tacvba"))
        assertFalse(isByArtist("", "x"))
        assertFalse(isByArtist("x", ""))
    }

    // ---- secciones
    @Test fun artistModes() {
        val lib = listOf("a", "b", "c"); val fol = listOf("b", "z")
        assertEquals(ArtistSections(listOf("b", "z"), emptyList()), artistSections("followed", lib, fol))
        assertEquals(ArtistSections(emptyList(), listOf("a", "b", "c", "z")), artistSections("all", lib, fol))
        assertEquals(ArtistSections(listOf("b", "z"), listOf("a", "c")), artistSections("both", lib, fol))
        assertEquals(artistSections("all", lib, fol), artistSections("rarísimo", lib, fol))     // modo desconocido = todos
    }

    // ---- discografía
    @Test fun releasesSortedByYearUnknownLast() {
        val l = listOf(rel("1", "B", 2001), rel("2", "A", 1999), rel("3", "Sin año", 0), rel("4", "C", 2001))
        assertEquals(listOf("1", "4", "2", "3"), sortReleases(l, true).map { it.browseId })      // empate de año: por nombre
        assertEquals(listOf("2", "1", "4", "3"), sortReleases(l, false).map { it.browseId })
    }

    @Test fun duplicateReleasesAreDropped() {
        val l = listOf(rel("1", "Abbey Road", 1969), rel("1", "Abbey Road", 1969), rel("2", "abbey  road", 1969), rel("3", "Abbey Road", 2019))
        assertEquals(listOf("1", "3"), dedupeReleases(l).map { it.browseId })
        assertEquals(listOf("1", "3", "4"), mergeReleases(listOf(rel("1", "X", 1), rel("3", "Y", 2)), listOf(rel("3", "Y", 2), rel("4", "Z", 3))).map { it.browseId })
    }

    @Test fun collaborationAlbumsByOthersAreSeparated() {
        val l = listOf(rel("1", "Propio", 2000, "Soda Stereo"), rel("2", "Ajeno", 2001, "Otro"), rel("3", "Sin dato", 2002))
        assertEquals(listOf("1", "3"), ownReleases(l, "Soda Stereo").map { it.browseId })
    }

    // ---- radios
    private val pool = listOf(
        r("a1", "Money", "Pink Floyd"), r("a2", "Time", "Pink Floyd"), r("a3", "Us and Them", "Pink Floyd"),
        r("b1", "Space Oddity", "David Bowie"), r("b2", "Heroes", "David Bowie"),
        r("c1", "Comfortably Numb (Karaoke Version)", "Karaoke Band"),
        r("d1", "Wish You Were Here", "Pink Floyd, Roger Waters")
    )

    @Test fun artistRadioNeverContainsOtherArtists() {
        val out = shapeRadio(RadioMode.ARTIST, "seed", "Pink Floyd", "Echoes", pool, emptySet(), none)
        assertTrue(out.isNotEmpty())
        assertTrue(out.all { isByArtist(it.artist, "Pink Floyd") })
        assertEquals(listOf("a1", "a2", "a3", "d1"), out.map { it.id })
    }

    @Test fun similarRadioMixesArtistsButNotKaraokeAndNotSeed() {
        val out = shapeRadio(RadioMode.SIMILAR, "a1", "Pink Floyd", "Money", pool, emptySet(), none)
        assertFalse(out.any { it.id == "a1" })              // la canción de origen no se repite
        assertFalse(out.any { it.id == "c1" })              // karaoke fuera
        assertTrue(out.any { it.artist == "David Bowie" })
    }

    @Test fun similarRadioKeepsKaraokeIfYouAskedForIt() {
        val out = shapeRadio(RadioMode.SIMILAR, "k0", "Karaoke Band", "Algo (Karaoke)", pool, emptySet(), none)
        assertTrue(out.any { it.id == "c1" })
    }

    @Test fun discoverDropsArtistsYouAlreadyHave() {
        val out = shapeRadio(RadioMode.DISCOVER, "a1", "Pink Floyd", "Money", pool, setOf(normLoose("David Bowie")), none)
        assertTrue(out.none { it.artist == "David Bowie" })
        assertTrue(out.none { isByArtist(it.artist, "Pink Floyd") })
        assertTrue(out.none { it.id == "d1" })                                // colaboración con el artista de origen: tampoco es descubrir
    }

    @Test fun discoverKeepsNewArtistsWithAtMostTwoEach() {
        val many = (1..6).map { r("n$it", "Tema $it", "Artista Nuevo") } + r("o1", "Otro", "Otro Nuevo")
        val out = shapeRadio(RadioMode.DISCOVER, "s", "Semilla", "X", many, setOf("alguien"), none)
        assertEquals(2, out.count { it.artist == "Artista Nuevo" })
        assertEquals(1, out.count { it.artist == "Otro Nuevo" })
    }

    @Test fun blockedSongsAndArtistsAreRemovedInEveryMode() {
        val block: (Remote) -> Boolean = { it.id == "a2" || it.artist == "David Bowie" }
        for (m in RadioMode.all) {
            val out = shapeRadio(m, "s", "Pink Floyd", "X", pool, emptySet(), block)
            assertTrue(m, out.none { it.id == "a2" || it.artist == "David Bowie" })
        }
    }

    @Test fun sameSongUploadedTwiceAppearsOnce() {
        val l = listOf(r("x1", "Money", "Pink Floyd"), r("x2", "Money (Official Audio)", "Pink Floyd"), r("x1", "Money", "Pink Floyd"))
        assertEquals(listOf("x1"), shapeRadio(RadioMode.SIMILAR, "s", "Otro", "Otra", l, emptySet(), none).map { it.id })
    }

    @Test fun similarCapsOneArtistAndSpreadsThem() {
        val l = (1..10).map { r("p$it", "P$it", "Pink Floyd") } + (1..3).map { r("q$it", "Q$it", "Queen") }
        val out = shapeRadio(RadioMode.SIMILAR, "s", "Otro", "Otra", l, emptySet(), none, perArtist = 4)
        assertEquals(4, out.count { it.artist == "Pink Floyd" })
        assertEquals(3, out.count { it.artist == "Queen" })
        out.zipWithNext().forEach { (a, b) -> if (out.count { it.artist != a.artist } > 0) assertTrue(a.artist != b.artist || out.all { it.artist == a.artist }) }
    }

    @Test fun unknownModeFallsBackToSimilar() {
        assertEquals("similar", RadioMode.valid("loquesea"))
        assertEquals(shapeRadio(RadioMode.SIMILAR, "a1", "Pink Floyd", "Money", pool, emptySet(), none),
            shapeRadio("loquesea", "a1", "Pink Floyd", "Money", pool, emptySet(), none))
    }

    @Test fun artistRadioListStartsWithPopularAndStaysOnArtist() {
        val popular = (1..8).map { r("t$it", "Hit $it", "Soda Stereo") } + r("zz", "Ajena", "Otro")
        val rest = (1..6).map { r("s$it", "Deep $it", "Soda Stereo") } + r("t1", "Hit 1", "Soda Stereo") + r("yy", "Ajena 2", "Alguien")
        val out = artistRadioList("Soda Stereo", popular, rest, none, seed = 7)
        assertEquals(listOf("t1", "t2", "t3", "t4", "t5"), out.take(5).map { it.id })
        assertTrue(out.all { it.artist == "Soda Stereo" })
        assertEquals(out.size, out.map { it.id }.toSet().size)               // sin repetidas
        assertEquals(8 + 6, out.size)                                         // las populares 6-8 no se pierden
        // misma semilla = mismo orden (reproducible); otra semilla = otro orden
        assertEquals(out.map { it.id }, artistRadioList("Soda Stereo", popular, rest, none, seed = 7).map { it.id })
    }

    @Test fun artistRadioListRespectsBlockedAndMax() {
        val popular = (1..10).map { r("t$it", "Hit $it", "A") }
        val out = artistRadioList("A", popular, emptyList(), { it.id == "t2" }, seed = 1, max = 4)
        assertEquals(4, out.size)
        assertTrue(out.none { it.id == "t2" })
    }
}
