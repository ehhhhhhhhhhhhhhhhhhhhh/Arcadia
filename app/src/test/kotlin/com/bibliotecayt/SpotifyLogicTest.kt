package com.bibliotecayt.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpotifyLogicTest {
    private val id = "37i9dQZF1DXcBWIGoYBM5M"          // 22 caracteres, como los de Spotify

    @Test fun linkVariants() {
        assertEquals(SpotifyLink(SpotifyKind.PLAYLIST, id), parseSpotifyLink("https://open.spotify.com/playlist/$id?si=abc123"))
        assertEquals(SpotifyLink(SpotifyKind.PLAYLIST, id), parseSpotifyLink("  open.spotify.com/intl-es/playlist/$id "))
        assertEquals(SpotifyLink(SpotifyKind.ALBUM, id), parseSpotifyLink("https://open.spotify.com/intl-pt-br/album/$id"))
        assertEquals(SpotifyLink(SpotifyKind.PLAYLIST, id), parseSpotifyLink("https://open.spotify.com/embed/playlist/$id"))
        assertEquals(SpotifyLink(SpotifyKind.TRACK, id), parseSpotifyLink("spotify:track:$id"))
        assertNull(parseSpotifyLink("https://www.youtube.com/playlist?list=PL123"))
        assertNull(parseSpotifyLink("https://open.spotify.com/playlist/corto"))
        assertEquals("https://open.spotify.com/embed/playlist/$id", spotifyEmbedUrl(SpotifyLink(SpotifyKind.PLAYLIST, id)))
    }

    @Test fun csvQuotesCommasAndNewlines() {
        val rows = parseCsv("﻿a,b,c\r\n\"x, y\",\"dice \"\"hola\"\"\",z\n\n\"línea1\nlínea2\",,fin\n")
        assertEquals(3, rows.size)
        assertEquals(listOf("a", "b", "c"), rows[0])
        assertEquals(listOf("x, y", "dice \"hola\"", "z"), rows[1])
        assertEquals(listOf("línea1\nlínea2", "", "fin"), rows[2])
        assertEquals(';', detectDelimiter("Titulo;Artista;Album"))
        assertEquals(',', detectDelimiter("\"a;b\",c,d"))
        assertEquals('\t', detectDelimiter("a\tb\tc"))
        assertEquals(',', detectDelimiter("sin separadores"))
    }

    @Test fun exportifyCsv() {
        val csv = "Track URI,Track Name,Album Name,Artist Name(s),Release Date,Duration (ms),Popularity\n" +
            "spotify:track:1,Persiana Americana,Signos,Soda Stereo,1986,262000,70\n" +
            "spotify:track:2,\"Hola, mundo\",Álbum X,Artista A;Artista B,2020,185500,10\n" +
            ",,,,,,\n" +
            "spotify:track:3,,Sin título,Nadie,2000,1000,1\n"
        val p = parseSpotifyCsv(csv, "Mi lista")
        assertEquals("Mi lista", p.name); assertNull(p.problem)
        assertEquals(2, p.items.size); assertEquals(1, p.skipped)
        assertEquals(ImportItem("Persiana Americana", "Soda Stereo", "Signos", 262), p.items[0])
        assertEquals("Artista A, Artista B", p.items[1].artist)
        assertEquals(186L, p.items[1].durationSec)           // 185,5 s redondea
    }

    @Test fun spanishSemicolonCsvWithClockDuration() {
        val csv = "Título;Artista;Álbum;Duración\nVida de perros;Charly García;Clics modernos;3:45\nOtra;Alguien;;225\n"
        val p = parseSpotifyCsv(csv)
        assertNull(p.problem)
        assertEquals(2, p.items.size)
        assertEquals(225L, p.items[0].durationSec); assertEquals(225L, p.items[1].durationSec)
        assertNull(p.items[1].album)
    }

    @Test fun csvProblems() {
        assertNotNull(parseSpotifyCsv("").problem)
        assertNotNull(parseSpotifyCsv("a,b,c").problem)
        assertNotNull(parseSpotifyCsv("x,y\n1,2\n").problem)       // sin columna de título
    }

    @Test fun jsonPlaylistsAndLibrary() {
        val json = """{"playlists":[{"name":"Rock","items":[
            {"track":{"trackName":"Canción 1","artistName":"Banda","albumName":"Disco","trackUri":"spotify:track:a"}},
            {"track":null,"episode":{"name":"Podcast"}},
            {"track":{"trackName":"Canción 2","artistName":"Otra","albumName":"","trackUri":"spotify:track:b"}}]}],
            "tracks":[{"artist":"X","album":"Y","track":"Tema","uri":"spotify:track:c"}]}"""
        val l = parseSpotifyJson(json)
        assertEquals(2, l.size)
        assertEquals("Rock", l[0].name); assertEquals(2, l[0].items.size); assertEquals(1, l[0].skipped)
        assertNull(l[0].items[1].album)
        assertEquals("Canciones que me gustan (Spotify)", l[1].name)
        assertEquals(ImportItem("Tema", "X", "Y", 0), l[1].items[0])
    }

    @Test fun jsonHistoryKeepsEachSongOnce() {
        val json = """[{"master_metadata_track_name":"Uno","master_metadata_album_artist_name":"A","master_metadata_album_album_name":"D","ms_played":1000},
            {"master_metadata_track_name":"uno","master_metadata_album_artist_name":"a","ms_played":5},
            {"master_metadata_track_name":null,"episode_name":"Podcast"},
            {"master_metadata_track_name":"Dos","master_metadata_album_artist_name":"B"}]"""
        val l = parseSpotifyJson(json)
        assertEquals(1, l.size); assertEquals(listOf("Uno", "Dos"), l[0].items.map { it.title }); assertEquals(1, l[0].skipped)
        val old = parseSpotifyJson("""[{"endTime":"2020-01-01 10:00","artistName":"Z","trackName":"Vieja","msPlayed":100}]""")
        assertEquals("Vieja", old[0].items[0].title)
    }

    @Test fun jsonProblems() {
        assertNotNull(parseSpotifyJson("esto no es json")[0].problem)
        assertNotNull(parseSpotifyJson("{\"otra\":1}")[0].problem)
        assertNotNull(parseSpotifyJson("{ roto")[0].problem)
    }

    @Test fun embedPageIsReadDefensively() {
        val html = """<html><script id="__NEXT_DATA__" type="application/json">{"props":{"pageProps":{"state":{"data":{"entity":
            {"name":"Mis temas","trackList":[{"title":"Uno","subtitle":"Banda A,${' '}Banda B","duration":201000},
            {"title":"","subtitle":"x"},{"title":"Dos","subtitle":"Solista","duration":0}]}}}}}}</script></html>"""
        val p = parseSpotifyEmbed(html)
        assertNull(p.problem); assertEquals("Mis temas", p.name)
        assertEquals(2, p.items.size); assertEquals(1, p.skipped)
        assertEquals(ImportItem("Uno", "Banda A, Banda B", null, 201), p.items[0])
        assertTrue(p.note!!.contains("primeras"))
        assertNotNull(parseSpotifyEmbed("<html>nada</html>").problem)
        assertNotNull(parseSpotifyEmbed("<script id=\"__NEXT_DATA__\">{\"a\":1}</script>").problem)
    }

    @Test fun bigListsAreCappedAndDedupedWithNote() {
        val sb = StringBuilder("Track Name,Artist Name(s)\n")
        for (i in 1..520) sb.append("Tema $i,Artista\n")
        sb.append("Tema 1,Artista\n")
        val p = parseSpotifyCsv(sb.toString())
        assertEquals(MAX_IMPORT_ITEMS, p.items.size)
        assertTrue(p.note!!.contains("500")); assertTrue(p.note!!.contains("repetidas"))
        val d = dedupeItems(listOf(ImportItem("Hola (Remastered)", "A, B"), ImportItem("hola", "a"), ImportItem("Chau", "a")))
        assertEquals(2, d.size)
    }

    private fun r(id: String, t: String, a: String, d: Long, album: String? = null) = Remote(id, t, a, album, d, "")

    @Test fun sameSongIsSure() {
        val item = ImportItem("Persiana Americana", "Soda Stereo", "Signos", 262)
        assertEquals(MatchLevel.SURE, levelOf(matchScore(item, r("1", "Persiana Americana", "Soda Stereo", 261, "Signos"))))
        // remasterizada y con "feat": sigue siendo la misma
        assertEquals(MatchLevel.SURE, levelOf(matchScore(item, r("2", "Persiana Americana - Remasterizado 2007", "Soda Stereo", 264))))
    }

    @Test fun wrongArtistOrTitleIsNeverSure() {
        val item = ImportItem("Persiana Americana", "Soda Stereo", null, 262)
        assertNotEquals(MatchLevel.SURE, levelOf(matchScore(item, r("1", "Persiana Americana", "Una banda tributo cualquiera", 262))))
        assertNotEquals(MatchLevel.SURE, levelOf(matchScore(item, r("2", "De música ligera", "Soda Stereo", 262))))
    }

    private fun assertNotEquals(a: Any, b: Any) = org.junit.Assert.assertNotEquals(a, b)

    @Test fun otherVersionsLoseScore() {
        val item = ImportItem("Zoom", "Soda Stereo", null, 250)
        val studio = matchScore(item, r("1", "Zoom", "Soda Stereo", 250))
        val live = matchScore(item, r("2", "Zoom (En Vivo)", "Soda Stereo", 250))
        val karaoke = matchScore(item, r("3", "Zoom (Karaoke)", "Soda Stereo", 250))
        assertTrue(studio > live); assertTrue(studio > karaoke)
        // si la lista de Spotify ya era la versión en vivo, no se castiga
        val liveItem = ImportItem("Zoom (En Vivo)", "Soda Stereo", null, 250)
        assertTrue(matchScore(liveItem, r("2", "Zoom (En Vivo)", "Soda Stereo", 250)) >= MATCH_SURE)
    }

    @Test fun durationBreaksTies() {
        val item = ImportItem("Tema", "Artista", null, 200)
        assertTrue(matchScore(item, r("a", "Tema", "Artista", 201)) > matchScore(item, r("b", "Tema", "Artista", 240)))
        // sin duración conocida: no se castiga ni se premia de más
        val noDur = ImportItem("Tema", "Artista")
        assertTrue(matchScore(noDur, r("a", "Tema", "Artista", 201)) >= MATCH_SURE)
    }

    @Test fun rankingOrdersDedupesAndFilters() {
        val item = ImportItem("Tema", "Artista", null, 200)
        val list = listOf(
            r("x1", "Otra cosa distinta", "Nadie", 100), r("b", "Tema (Live)", "Artista", 205), r("a", "Tema", "Artista", 200),
            r("a", "Tema", "Artista", 200), r("c", "Tema", "Artista", 230)
        )
        val c = rankCandidates(item, list)
        assertEquals("a", c[0].remote.id)
        assertEquals(c.map { it.remote.id }.distinct().size, c.size)
        assertFalse(c.any { it.remote.id == "x1" })
        assertTrue(c.zipWithNext().all { (p, n) -> p.score >= n.score })
        assertEquals(2, rankCandidates(item, list, max = 2).size)
        assertTrue(rankCandidates(item, emptyList()).isEmpty())
    }

    @Test fun autoChoiceFollowsLevels() {
        val sure = listOf(Candidate(r("1", "a", "b", 1), 90))
        val doubt = listOf(Candidate(r("1", "a", "b", 1), 60))
        val none = listOf(Candidate(r("1", "a", "b", 1), 35))
        assertEquals(0, autoChoice(sure)); assertNull(autoChoice(doubt)); assertEquals(0, autoChoice(doubt, acceptDoubtful = true))
        assertNull(autoChoice(none, true)); assertNull(autoChoice(emptyList()))
        assertEquals(MatchLevel.SURE, levelOf(80)); assertEquals(MatchLevel.DOUBTFUL, levelOf(79)); assertEquals(MatchLevel.NONE, levelOf(49))
    }

    @Test fun searchQueryUsesCleanTitleAndMainArtist() {
        assertEquals("Hola Calle 13", searchQueryFor(ImportItem("Hola (Remastered 2011)", "Calle 13, Café Tacvba")))
        assertEquals("Solo título", searchQueryFor(ImportItem("Solo título", "")))
    }
}
