package com.bibliotecayt.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PrefetchLogicTest {
    private fun env(enabled: Boolean = true, mode: Boolean = true, metered: Boolean = false, wifiOnly: Boolean = false, power: Boolean = false,
                    free: Long = 5L shl 30, limit: Long = 500L shl 20, used: Long = 0) = PrefetchEnv(enabled, mode, metered, wifiOnly, power, free, limit, used)

    @Test fun headBytesGrowsWithSecondsAndIsBounded() {
        assertTrue(headBytes(25) > headBytes(10))
        assertEquals(headBytes(5), headBytes(0))
        assertEquals(headBytes(120), headBytes(9999))
    }

    @Test fun cacheKeyRoundTripsAndIncludesQuality() {
        val k = mediaCacheKey("abc12345678", "best")
        assertEquals("abc12345678", videoIdOfCacheKey(k))
        assertTrue(mediaCacheKey("abc12345678", "low") != k)
        assertNull(videoIdOfCacheKey("otra-cosa"))
    }

    @Test fun aPartialSongIsNeverComplete() {
        assertFalse(isComplete(0, 0))
        assertFalse(isComplete(5_000_000, headBytes(25)))
        assertTrue(isComplete(5_000_000, 5_000_000))
    }

    @Test fun prefetchOf25SecondsIsNotAPlaybackLimit() {
        val head = headBytes(25)
        val song = 4L * 1024 * 1024                      // una canción de ~4 MB
        assertTrue(head < song)                           // la cabecera cubre solo una parte...
        assertFalse(isComplete(song, head))               // ...y nunca se considera la canción completa
        val plan = bufferPlan(progressive = true)
        assertTrue(plan.maxMs >= 240_000)                 // ...y el reproductor sigue pidiendo y guardando el resto
        assertTrue(plan.maxMs > 25_000 * 8)
    }

    @Test fun savingDataKeepsTheSmallBuffer() {
        assertEquals(60_000, bufferPlan(false).maxMs)
        assertTrue(bufferPlan(true).minMs > bufferPlan(false).minMs)
    }

    @Test fun headAllowedRules() {
        assertTrue(headPrefetchAllowed(env()))
        assertFalse(headPrefetchAllowed(env(enabled = false)))
        assertFalse(headPrefetchAllowed(env(mode = false)))
        assertFalse(headPrefetchAllowed(env(metered = true, wifiOnly = true)))
        assertTrue(headPrefetchAllowed(env(metered = true, wifiOnly = false)))
        assertFalse(headPrefetchAllowed(env(free = 10L shl 20)))
    }

    @Test fun fullIsMoreCareful() {
        assertTrue(fullPrefetchAllowed(env()))
        assertFalse(fullPrefetchAllowed(env(power = true)))
        assertFalse(fullPrefetchAllowed(env(free = 200L shl 20)))
        assertFalse(fullPrefetchAllowed(env(limit = 20L shl 20, used = 10L shl 20)))
    }

    @Test fun bookRetriesWithBackoffAndGivesUp() {
        val b = PrefetchBook(maxAttempts = 3)
        assertTrue(b.canStart("a", false, 0))
        b.set("a", PrefetchPhase.HEAD)
        assertFalse(b.canStart("a", false, 1))
        b.failed("a", 1_000)
        assertFalse(b.canStart("a", false, 1_000 + 5_000))
        assertTrue(b.canStart("a", false, 1_000 + 16_000))
        b.failed("a", 20_000); b.failed("a", 100_000)
        assertFalse(b.canStart("a", false, 10_000_000))
    }

    @Test fun headDoneDoesNotBlockWantingFull() {
        val b = PrefetchBook()
        b.set("a", PrefetchPhase.DONE_HEAD)
        assertFalse(b.canStart("a", false, 0))
        assertTrue(b.canStart("a", true, 0))
        b.set("a", PrefetchPhase.DONE_FULL)
        assertFalse(b.canStart("a", true, 0))
    }

    @Test fun formatGuardDetectsMixedFormats() {
        val g = FormatGuard()
        assertEquals(FormatVerdict.FIRST, g.verify("ytstream:a#best", "251"))
        assertEquals(FormatVerdict.SAME, g.verify("ytstream:a#best", "251"))
        assertEquals(FormatVerdict.CHANGED, g.verify("ytstream:a#best", "140"))
        assertEquals(FormatVerdict.SAME, g.verify("ytstream:a#best", null))
        assertEquals("251", itagOf("https://x/videoplayback?a=1&itag=251&b=2"))
        assertNull(itagOf("https://x/y"))
    }

    @Test fun formatGuardPersists() {
        val g = FormatGuard(); g.verify("ytstream:a#best", "251"); g.verify("ytstream:b#low", "140")
        val h = FormatGuard(); h.restore(g.encode())
        assertEquals(FormatVerdict.SAME, h.verify("ytstream:a#best", "251"))
        assertEquals(FormatVerdict.CHANGED, h.verify("ytstream:b#low", "251"))
    }

    @Test fun formatGuardIsBounded() {
        val g = FormatGuard(max = 3)
        for (i in 0 until 10) g.verify("ytstream:$i#best", "251")
        assertTrue(g.encode().lines().size <= 3)
    }
}
