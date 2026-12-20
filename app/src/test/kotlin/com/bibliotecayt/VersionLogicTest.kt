package com.bibliotecayt

import com.bibliotecayt.data.*
import org.junit.Assert.*
import org.junit.Test

class VersionLogicTest {
    private fun r(id: String, title: String, artist: String = "Soda Stereo", dur: Long = 240) = Remote(id, title, artist, null, dur, "")

    @Test fun classifiesCommonVersions() {
        assertEquals(SongVersion.LIVE, classifyVersion("De música ligera (En Vivo)", "Soda Stereo"))
        assertEquals(SongVersion.REMIX, classifyVersion("Persiana Americana - Remix", "Soda Stereo"))
        assertEquals(SongVersion.ACOUSTIC, classifyVersion("Ella usó mi cabeza (Acústico)", "X"))
        assertEquals(SongVersion.COVER, classifyVersion("Zoom (Karaoke Version)", "Karaoke Hits"))
        assertEquals(SongVersion.LYRIC, classifyVersion("Zoom (Lyrics)", "X"))
        assertEquals(SongVersion.REMASTER, classifyVersion("Zoom - Remastered 2007", "X"))
        assertEquals(SongVersion.TOPIC, classifyVersion("Zoom", "Soda Stereo - Topic"))
        assertEquals(SongVersion.OFFICIAL, classifyVersion("Zoom", "Soda Stereo"))
        assertEquals(SongVersion.OFFICIAL, classifyVersion("Alive and Kicking", "Simple Minds"))    // "live" dentro de otra palabra no cuenta
    }

    @Test fun sameRecordingFromDifferentChannelsAppearsOnce() {
        val list = listOf(r("a", "Zoom", "Soda Stereo"), r("b", "Zoom", "Soda Stereo - Topic"), r("c", "Zoom (Official Audio)", "Soda Stereo", 241))
        assertEquals(listOf("a"), dedupeRecordings(list).map { it.id })
    }

    @Test fun realVersionsAreNeverHidden() {
        val list = listOf(r("a", "Zoom"), r("b", "Zoom (En Vivo)"), r("c", "Zoom - Remix"), r("d", "Zoom (Acústico)"), r("e", "Zoom", dur = 300))
        assertEquals(listOf("a", "b", "c", "d", "e"), dedupeRecordings(list).map { it.id })   // e: otra duración = otra versión
    }

    @Test fun unknownDurationCountsAsSame() {
        assertEquals(1, dedupeRecordings(listOf(r("a", "Zoom", dur = 0), r("b", "Zoom", dur = 240))).size)
    }

    @Test fun differentSongsOrArtistsStay() {
        assertEquals(3, dedupeRecordings(listOf(r("a", "Zoom"), r("b", "Zoom", "Otro Artista"), r("c", "Signos"))).size)
    }

    @Test fun repeatedIdsAreDropped() {
        assertEquals(1, dedupeRecordings(listOf(r("a", "Zoom"), r("a", "Zoom"))).size)
    }

    @Test fun labels() {
        assertNull(versionLabel(SongVersion.OFFICIAL))
        assertEquals("En vivo", versionLabel(SongVersion.LIVE))
    }
}
