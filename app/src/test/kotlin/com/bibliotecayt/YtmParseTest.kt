package com.bibliotecayt.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Respuestas de EJEMPLO armadas a mano con la forma que tiene YouTube Music (no son capturas reales):
 * sirven para comprobar que el lector no se rompe con campos faltantes y que entiende lo esperado.
 * La prueba contra el servicio real solo se puede hacer con internet, en el celular.
 */
class YtmParseTest {
    private fun run(text: String, id: String? = null) =
        "{\"text\":\"$text\"" + (if (id != null) ",\"navigationEndpoint\":{\"browseEndpoint\":{\"browseId\":\"$id\"}}" else "") + "}"
    private fun runs(vararg r: String) = "{\"runs\":[" + r.joinToString(",") + "]}"
    private fun thumbs(url: String) = "{\"musicThumbnailRenderer\":{\"thumbnail\":{\"thumbnails\":[{\"url\":\"${url}=w60-h60-l90-rj\"},{\"url\":\"${url}=w544-h544-l90-rj\"}]}}}"

    private fun songRow(id: String?, title: String, artistName: String, album: String?, dur: String, idx: String? = null): String {
        val by = buildList {
            add(run(artistName, "UCartist1")); add(run(" • "))
            if (album != null) { add(run(album, "MPREb_album1")); add(run(" • ")) }
            add(run(dur))
        }
        return "{\"musicResponsiveListItemRenderer\":{" +
            (if (id != null) "\"playlistItemData\":{\"videoId\":\"$id\"}," else "") +
            (if (idx != null) "\"index\":${runs(run(idx))}," else "") +
            "\"thumbnail\":${thumbs("https://lh3.googleusercontent.com/x")}," +
            "\"flexColumns\":[{\"musicResponsiveListItemFlexColumnRenderer\":{\"text\":${runs(run(title))}}}," +
            "{\"musicResponsiveListItemFlexColumnRenderer\":{\"text\":${runs(*by.toTypedArray())}}}]," +
            "\"fixedColumns\":[{\"musicResponsiveListItemFixedColumnRenderer\":{\"text\":${runs(run(dur))}}}]}}"
    }

    @Test fun searchSongsReadsRowsAndSkipsBrokenOnes() {
        val j = JSONObject("{\"contents\":[" +
            songRow("AAAAAAAAAA6", "Money", "Pink Floyd", "The Dark Side of the Moon", "6:22") + "," +
            songRow(null, "Sin id", "X", null, "1:00") + "," +
            songRow("BAD", "Id corto", "X", null, "1:00") + "," +
            songRow("AAAAAAAAAA6", "Money (duplicada)", "Pink Floyd", null, "6:22") + "]}")
        val r = YtmParse.songs(j)
        assertEquals(1, r.size)
        assertEquals("Money", r[0].title); assertEquals("Pink Floyd", r[0].artist)
        assertEquals("The Dark Side of the Moon", r[0].album); assertEquals(382L, r[0].durationSec)
        assertTrue(r[0].thumb.contains("w512-h512"))
    }

    @Test fun albumPageReadsHeaderAndTracksInOrder() {
        val header = "{\"musicResponsiveHeaderRenderer\":{" +
            "\"title\":${runs(run("The Dark Side of the Moon"))}," +
            "\"subtitle\":${runs(run("Álbum"), run(" • "), run("1973"))}," +
            "\"straplineTextOne\":${runs(run("Pink Floyd", "UCartist1"))}," +
            "\"secondSubtitle\":${runs(run("2 canciones"), run(" • "), run("10 minutos"))}," +
            "\"thumbnail\":${thumbs("https://lh3.googleusercontent.com/cover")}}}"
        val rows = songRow("AAAAAAAAAA1", "Speak to Me", "Pink Floyd", null, "1:08", "1") + "," + songRow("AAAAAAAAAA2", "Breathe", "Pink Floyd", null, "2:49", "2")
        val j = JSONObject("{\"header\":[$header],\"contents\":[$rows]}")
        val a = YtmParse.albumPage(j, "MPREb_x")
        assertNotNull(a); a!!
        assertEquals("The Dark Side of the Moon", a.name); assertEquals("Pink Floyd", a.artist); assertEquals("UCartist1", a.artistBrowseId)
        assertEquals(1973, a.year); assertEquals("Álbum", a.kind); assertEquals(600L, a.totalSeconds)
        assertEquals(listOf(1, 2), a.tracks.map { it.trackNo }); assertEquals(listOf("Speak to Me", "Breathe"), a.tracks.map { it.title })
        assertTrue(a.thumb.contains("lh3.googleusercontent.com/cover"))
    }

    @Test fun albumPageFallsBackToSumOfTracksAndPosition() {
        val j = JSONObject("{\"musicDetailHeaderRenderer\":{\"title\":${runs(run("Single X"))},\"subtitle\":${runs(run("Sencillo"), run(" • "), run("Alguien", "UCz"), run(" • "), run("2021"))}}," +
            "\"contents\":[" + songRow("AAAAAAAAAA1", "Single X", "Alguien", null, "3:00") + "," + songRow("AAAAAAAAAA2", "Single X (Remix)", "Alguien", null, "3:30") + "]}")
        val a = YtmParse.albumPage(j, "MPREb_y")!!
        assertEquals("Sencillo", a.kind); assertEquals(2021, a.year); assertEquals(390L, a.totalSeconds)
        assertEquals(listOf(1, 2), a.tracks.map { it.trackNo })
    }

    @Test fun albumPageOfNothingIsNull() {
        assertNull(YtmParse.albumPage(JSONObject("{}"), "x"))
        assertNull(YtmParse.albumPage(JSONObject("{\"a\":[1,2,{\"b\":null}]}"), "x"))
    }

    @Test fun spokenDurations() {
        assertEquals(4320L, YtmParse.parseSpokenDuration("1 hora, 12 minutos"))
        assertEquals(2520L, YtmParse.parseSpokenDuration("42 minutos"))
        assertEquals(3900L, YtmParse.parseSpokenDuration("1 hour, 5 minutes"))
        assertEquals(7380L, YtmParse.parseSpokenDuration("2 h 3 min"))
        assertEquals(0L, YtmParse.parseSpokenDuration("10 canciones"))
        assertEquals(0L, YtmParse.parseSpokenDuration(""))
    }

    private fun two(title: String, browse: String, sub: List<String>, thumb: String = "https://lh3.googleusercontent.com/r") =
        "{\"musicTwoRowItemRenderer\":{\"title\":${runs(run(title))},\"navigationEndpoint\":{\"browseEndpoint\":{\"browseId\":\"$browse\"}}," +
            "\"subtitle\":${runs(*sub.map { run(it) }.toTypedArray())},\"thumbnailRenderer\":${thumbs(thumb)}}}"

    private fun carousel(title: String, items: List<String>, more: String? = null) =
        "{\"musicCarouselShelfRenderer\":{\"header\":{\"musicCarouselShelfBasicHeaderRenderer\":{\"title\":${runs(run(title))}" +
            (if (more != null) ",\"moreContentButton\":{\"buttonRenderer\":{\"navigationEndpoint\":{\"browseEndpoint\":{\"browseId\":\"$more\",\"params\":\"PARAMS\"}}}}" else "") +
            "}},\"contents\":[${items.joinToString(",")}]}}"

    @Test fun artistPageReadsBioSectionsAndLinks() {
        val header = "{\"musicImmersiveHeaderRenderer\":{\"title\":${runs(run("Pink Floyd"))},\"description\":${runs(run("Banda británica "), run("de rock progresivo."))}," +
            "\"thumbnail\":${thumbs("https://lh3.googleusercontent.com/artist")}," +
            "\"subscriptionButton\":{\"subscribeButtonRenderer\":{\"subscriberCountText\":${runs(run("12 M de suscriptores"))}}}}}"
        val top = "{\"musicShelfRenderer\":{\"title\":${runs(run("Canciones"))},\"bottomEndpoint\":{\"browseEndpoint\":{\"browseId\":\"VLOLAK\"}},\"contents\":[" +
            songRow("AAAAAAAAAA6", "Money", "Pink Floyd", "The Dark Side of the Moon", "6:22") + "," +
            songRow("AAAAAAAAAA4", "Time", "Pink Floyd", "The Dark Side of the Moon", "6:53") + "]}}"
        val albums = carousel("Álbumes", listOf(two("The Wall", "MPREb_wall", listOf("Álbum", " • ", "1979")), two("Animals", "MPREb_animals", listOf("Álbum", " • ", "1977"))), "MPADartist")
        val singles = carousel("Sencillos y EP", listOf(two("Hey You", "MPREb_hey", listOf("Sencillo", " • ", "1980"))))
        val appears = carousel("Aparece en", listOf(two("Tributo", "MPREb_trib", listOf("Álbum", " • ", "Varios", " • ", "2000"))))
        val fans = carousel("Los fans también escuchan", listOf("{\"musicTwoRowItemRenderer\":{\"title\":${runs(run("Roger Waters"))},\"navigationEndpoint\":{\"browseEndpoint\":{\"browseId\":\"UCrw\"}},\"subtitle\":${runs(run("5 M de suscriptores"))}}}"))
        val videos = carousel("Videos", listOf(two("Algún video", "MPREb_video_no", listOf("Video"))))
        val j = JSONObject("{\"header\":$header,\"contents\":[$top,$albums,$singles,$videos,$appears,$fans]}")
        val a = YtmParse.artistPage(j, "UCartist1")
        assertNotNull(a); a!!
        assertEquals("Pink Floyd", a.name); assertEquals("Banda británica de rock progresivo.", a.bio); assertEquals("12 M de suscriptores", a.subscribers)
        assertEquals(listOf("Money", "Time"), a.topSongs.map { it.title }); assertEquals("VLOLAK", a.moreSongsBrowseId)
        assertEquals(listOf("The Wall", "Animals"), a.albums.map { it.name }); assertEquals(listOf(1979, 1977), a.albums.map { it.year })
        assertEquals("MPADartist", a.moreAlbums?.browseId); assertEquals("PARAMS", a.moreAlbums?.params)
        assertEquals(listOf("Hey You"), a.singles.map { it.name }); assertEquals("Sencillo", a.singles[0].kind)
        assertEquals(listOf("Tributo"), a.appearsOn.map { it.name }); assertEquals("Varios", a.appearsOn[0].artist)
        assertEquals(listOf("Roger Waters"), a.similar.map { it.name })
    }

    @Test fun artistPageWithoutNameIsNullAndEmptySectionsAreFine() {
        assertNull(YtmParse.artistPage(JSONObject("{}"), "UCx"))
        val j = JSONObject("{\"header\":{\"musicVisualHeaderRenderer\":{\"title\":${runs(run("Solo Nombre"))}}}}")
        val a = YtmParse.artistPage(j, "UCx")!!
        assertEquals("Solo Nombre", a.name); assertTrue(a.albums.isEmpty() && a.topSongs.isEmpty() && a.bio.isEmpty())
    }

    @Test fun releasesGridKeepsOnlyAlbumsInOrder() {
        val j = JSONObject("{\"gridRenderer\":{\"items\":[" + two("B", "MPREb_b", listOf("Álbum", " • ", "2001")) + "," +
            two("Canal", "UCzzz", listOf("Artista")) + "," + two("A", "MPREb_a", listOf("EP", " • ", "1999")) + "," + two("B otra vez", "MPREb_b", listOf("Álbum")) + "]}}")
        val r = YtmParse.releases(j)
        assertEquals(listOf("B", "A"), r.map { it.name }); assertEquals("EP", r[1].kind)
    }

    @Test fun artistSearchHits() {
        val row = { id: String, name: String, sub: String ->
            "{\"musicResponsiveListItemRenderer\":{\"navigationEndpoint\":{\"browseEndpoint\":{\"browseId\":\"$id\"}},\"thumbnail\":${thumbs("https://lh3.googleusercontent.com/a")}," +
                "\"flexColumns\":[{\"musicResponsiveListItemFlexColumnRenderer\":{\"text\":${runs(run(name))}}},{\"musicResponsiveListItemFlexColumnRenderer\":{\"text\":${runs(run("Artista"), run(" • "), run(sub))}}}]}}"
        }
        val j = JSONObject("{\"c\":[" + row("UC111", "Pink Floyd", "12 M de suscriptores") + "," + row("MPREb_alb", "No es artista", "x") + "," + row("UC111", "Repetido", "y") + "]}")
        val h = YtmParse.artistHits(j)
        assertEquals(1, h.size); assertEquals("Pink Floyd", h[0].name); assertEquals("12 M de suscriptores", h[0].subtitle)
    }

    @Test fun albumHitsOfSearch() {
        val row = "{\"musicResponsiveListItemRenderer\":{\"navigationEndpoint\":{\"browseEndpoint\":{\"browseId\":\"MPREb_wall\"}},\"thumbnail\":${thumbs("https://lh3.googleusercontent.com/w")}," +
            "\"flexColumns\":[{\"musicResponsiveListItemFlexColumnRenderer\":{\"text\":${runs(run("The Wall"))}}},{\"musicResponsiveListItemFlexColumnRenderer\":{\"text\":${runs(run("Álbum"), run(" • "), run("Pink Floyd", "UC111"), run(" • "), run("1979"))}}}]}}"
        val h = YtmParse.albumHits(JSONObject("{\"c\":[$row]}"))
        assertEquals(1, h.size); assertEquals("The Wall", h[0].name); assertEquals("Pink Floyd", h[0].artist)
    }

    @Test fun radioReadsPanelItems() {
        val item = "{\"playlistPanelVideoRenderer\":{\"videoId\":\"AAAAAAAAAA6\",\"title\":${runs(run("Money"))},\"longBylineText\":${runs(run("Pink Floyd", "UC111"), run(" • "), run("DSOTM", "MPREb_1"))}," +
            "\"lengthText\":${runs(run("6:22"))},\"thumbnail\":{\"thumbnails\":[{\"url\":\"https://lh3.googleusercontent.com/t=w60-h60\"}]}}}"
        val r = YtmParse.radio(JSONObject("{\"c\":[$item]}"))
        assertEquals(1, r.size); assertEquals(382L, r[0].durationSec); assertEquals("DSOTM", r[0].album)
    }
}
