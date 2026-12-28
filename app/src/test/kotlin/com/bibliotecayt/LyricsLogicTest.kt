package com.bibliotecayt

import com.bibliotecayt.data.*
import org.junit.Assert.*
import org.junit.Test

class LyricsLogicTest {
    private val lrc = "[00:10.00] Primera línea\n[00:20.50] Segunda línea\n[00:30.00] Tercera con ñandú"

    @Test fun syncedRowsKeepTheirTimes() {
        val rows = lyricRows("x", lrc, useSynced = true)
        assertEquals(3, rows.size)
        assertEquals(10_000L, rows[0].ms)
        assertTrue(lyricsAreSynced(rows))
    }

    @Test fun notSyncedWhenNotAllowedOrMissing() {
        val a = lyricRows("uno\n\ndos", lrc, useSynced = false)
        assertEquals(listOf("uno", "", "dos"), a.map { it.text })
        assertFalse(lyricsAreSynced(a))
        assertEquals(-1, currentLyricIndex(a, 99_000))               // no se finge sincronización
        assertFalse(lyricsAreSynced(lyricRows("uno", null, true)))
    }

    @Test fun currentLineFollowsPosition() {
        val rows = lyricRows("", lrc, true)
        assertEquals(-1, currentLyricIndex(rows, 5_000))
        assertEquals(0, currentLyricIndex(rows, 10_000))
        assertEquals(1, currentLyricIndex(rows, 25_000))
        assertEquals(2, currentLyricIndex(rows, 999_000))
    }

    @Test fun searchIgnoresCaseAccentsAndOrder() {
        val rows = lyricRows("", lrc, true)
        assertEquals(listOf(2), searchLyricRows(rows, "ÑANDU"))
        assertEquals(listOf(0, 1), searchLyricRows(rows, "línea"))
        assertEquals(listOf(0, 1), searchLyricRows(rows, "linea"))
        assertEquals(listOf(1), searchLyricRows(rows, "línea segunda"))
        assertTrue(searchLyricRows(rows, "").isEmpty())
        assertTrue(searchLyricRows(rows, "   ").isEmpty())
        assertTrue(searchLyricRows(rows, "inexistente").isEmpty())
    }

    @Test fun matchStepWrapsAround() {
        assertEquals(-1, stepMatch(-1, 0, 1))
        assertEquals(0, stepMatch(-1, 3, 1))
        assertEquals(2, stepMatch(-1, 3, -1))
        assertEquals(0, stepMatch(2, 3, 1))
        assertEquals(2, stepMatch(0, 3, -1))
    }

    @Test fun editKeepsSyncWhenTimesRemain() {
        val e = applyLyricsEdit(lrc)
        assertEquals(lrc, e.synced)
        assertEquals("Primera línea\nSegunda línea\nTercera con ñandú", e.plain)
    }

    @Test fun editDropsSyncWhenTimesAreRemoved() {
        val e = applyLyricsEdit("  Hola\nmundo  ")
        assertNull(e.synced)
        assertEquals("Hola\nmundo", e.plain)
    }

    @Test fun editableTextPrefersTheSyncedVersion() {
        assertEquals(lrc, editableLyrics("plano", lrc))
        assertEquals("plano", editableLyrics("plano", null))
        assertEquals("plano", editableLyrics("plano", "sin marcas"))
    }
}

class LyricsAutoTest {
    @org.junit.Test fun autoFetchRules() {
        val now = 10_000_000_000L
        org.junit.Assert.assertTrue(shouldAutoFetch(true, false, true, null, now))
        org.junit.Assert.assertFalse(shouldAutoFetch(false, false, true, null, now))          // apagado
        org.junit.Assert.assertFalse(shouldAutoFetch(true, true, true, null, now))            // ya tiene letra
        org.junit.Assert.assertFalse(shouldAutoFetch(true, false, false, null, now))          // la regla de red no deja
        org.junit.Assert.assertFalse(shouldAutoFetch(true, false, true, now - 1000, now))     // se intentó recién
        org.junit.Assert.assertTrue(shouldAutoFetch(true, false, true, now - LYRICS_RETRY_MS, now))
        org.junit.Assert.assertTrue(shouldAutoFetch(true, false, true, now + 5000, now))      // reloj atrás
    }

    @Test fun widgetShowsCurrentAndNextLine() {
        val rows = listOf(LyricRow(1000, "Uno"), LyricRow(5000, ""), LyricRow(9000, "Tres"))
        assertEquals(WidgetLyric("Uno", "♪", 0), widgetLyric(rows, 2000))
        assertEquals(WidgetLyric("♪", "Tres", 1), widgetLyric(rows, 6000))
        assertEquals(WidgetLyric("Tres", "", 2), widgetLyric(rows, 12000))
    }

    @Test fun widgetBeforeTheFirstLineAnnouncesIt() {
        val rows = listOf(LyricRow(4000, "Uno"), LyricRow(8000, "Dos"))
        val w = widgetLyric(rows, 500)
        assertEquals("♪", w.current); assertEquals("Uno", w.next); assertEquals(-2, w.index)
    }

    @Test fun widgetWithoutSyncedLyricsShowsNothing() {
        assertEquals(WidgetLyric("", "", -1), widgetLyric(listOf(LyricRow(null, "a"), LyricRow(null, "b")), 1000))
        assertEquals(WidgetLyric("", "", -1), widgetLyric(emptyList(), 1000))
    }
}
