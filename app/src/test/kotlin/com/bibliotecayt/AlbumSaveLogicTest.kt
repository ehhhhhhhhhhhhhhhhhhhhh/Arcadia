package com.bibliotecayt

import com.bibliotecayt.data.*
import org.junit.Assert.*
import org.junit.Test

class AlbumSaveLogicTest {
    private fun sv(reason: String) = SavedAlbum("k", "Álbum", "Artista", null, reason, 1L)

    @Test fun eachModeSavesOnlyOnItsOwnTrigger() {
        assertTrue(shouldAutoSave(AlbumSaveMode.SONG_LIKE, SaveTrigger.SONG_LIKED))
        assertFalse(shouldAutoSave(AlbumSaveMode.SONG_LIKE, SaveTrigger.ALBUM_LIKED))
        assertFalse(shouldAutoSave(AlbumSaveMode.SONG_LIKE, SaveTrigger.SONG_PLAYED))
        assertTrue(shouldAutoSave(AlbumSaveMode.ALBUM_LIKE, SaveTrigger.ALBUM_LIKED))
        assertFalse(shouldAutoSave(AlbumSaveMode.ALBUM_LIKE, SaveTrigger.SONG_LIKED))
        assertTrue(shouldAutoSave(AlbumSaveMode.ON_PLAY, SaveTrigger.SONG_PLAYED))
        assertFalse(shouldAutoSave(AlbumSaveMode.ON_PLAY, SaveTrigger.SONG_LIKED))
        for (t in SaveTrigger.values()) assertFalse(shouldAutoSave(AlbumSaveMode.OFF, t))
        for (t in SaveTrigger.values()) assertFalse(shouldAutoSave("cualquier cosa", t))
    }

    @Test fun noDuplicatesAndManualWins() {
        val auto = sv(REASON_SONG_LIKE)
        assertEquals(auto, mergeSaved(auto, sv(REASON_PLAY)))
        assertEquals(REASON_MANUAL, mergeSaved(auto, sv(REASON_MANUAL)).reason)
        assertEquals(REASON_MANUAL, mergeSaved(sv(REASON_MANUAL), sv(REASON_SONG_LIKE)).reason)
        assertEquals(auto, mergeSaved(null, auto))
    }

    @Test fun unlikingASongKeepsTheAlbumWhenSomethingElseHoldsIt() {
        assertTrue(shouldUnsaveAfterSongUnlike(sv(REASON_SONG_LIKE), 0, false))
        assertFalse("quedan otras canciones con ♥", shouldUnsaveAfterSongUnlike(sv(REASON_SONG_LIKE), 2, false))
        assertFalse("el álbum es favorito", shouldUnsaveAfterSongUnlike(sv(REASON_SONG_LIKE), 0, true))
        assertFalse("guardado a mano", shouldUnsaveAfterSongUnlike(sv(REASON_MANUAL), 0, false))
        assertFalse("guardado por el ♥ del álbum", shouldUnsaveAfterSongUnlike(sv(REASON_ALBUM_LIKE), 0, false))
        assertFalse(shouldUnsaveAfterSongUnlike(null, 0, false))
    }

    @Test fun unlikingTheAlbumOnlyUnsavesWhatItSaved() {
        assertTrue(shouldUnsaveAfterAlbumUnlike(sv(REASON_ALBUM_LIKE), 0))
        assertFalse(shouldUnsaveAfterAlbumUnlike(sv(REASON_ALBUM_LIKE), 1))
        assertFalse(shouldUnsaveAfterAlbumUnlike(sv(REASON_MANUAL), 0))
        assertFalse(shouldUnsaveAfterAlbumUnlike(sv(REASON_SONG_LIKE), 0))
    }

    @Test fun codecRoundTrips() {
        val a = SavedAlbum("k1", "Nombre\ttab", "Art", "file:///x.jpg", REASON_PLAY, 99L)
        val b = SavedAlbum("k2", "Otro", "Art2", null, REASON_MANUAL, 5L)
        val back = decodeSaved(encodeSaved(listOf(a, b)))
        assertEquals(2, back.size)
        assertEquals("Nombre tab", back["k1"]!!.name)
        assertNull(back["k2"]!!.thumb)
        assertEquals(99L, back["k1"]!!.savedAt)
        assertTrue(decodeSaved("").isEmpty())
    }

    @Test fun modeValidation() {
        assertTrue(AlbumSaveMode.valid("songLike")); assertTrue(AlbumSaveMode.valid("off"))
        assertFalse(AlbumSaveMode.valid("x"))
    }
}
