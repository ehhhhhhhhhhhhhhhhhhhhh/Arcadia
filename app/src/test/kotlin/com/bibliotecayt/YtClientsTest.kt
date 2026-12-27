package com.bibliotecayt.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YtClientsTest {
    private fun p(c: String, ms: Long, ok: Boolean = true) = ClientProbe(c, ms, ok)

    @Test fun picksTheFastestThatReallyWorked() {
        val r = listOf(p("android_vr", 4_000, ok = false), p("tv", 8_000), p("web_embedded", 6_000), p("mweb", 3_000, ok = false))
        assertEquals("web_embedded", pickClient(r, 26_000))
    }

    @Test fun keepsTheNormalMethodUnlessTheGainIsClear() {
        assertNull(pickClient(listOf(p("tv", 20_000)), 26_000))        // 23 % menos: no alcanza
        assertEquals("tv", pickClient(listOf(p("tv", 18_000)), 26_000)) // 31 % menos
        assertNull(pickClient(emptyList(), 26_000))
        assertNull(pickClient(listOf(p("tv", 1_000, ok = false)), 26_000))
    }

    @Test fun neverPicksAnInvalidName() {
        assertNull(pickClient(listOf(p("tv; rm -rf", 1_000)), 26_000))
        assertFalse(validClient("a b")); assertFalse(validClient("TV")); assertFalse(validClient("")); assertFalse(validClient(null))
        assertFalse(validClient("x".repeat(50))); assertFalse(validClient("-tv")); assertFalse(validClient("tv;x=1")); assertFalse(validClient("tv x"))
        assertTrue(validClient("default,-tv_samsung"))
        assertTrue(validClient("android_vr"))
    }

    @Test fun stopsEarlyOnlyWhenGoodEnough() {
        assertTrue(shouldStopCalibration(p("tv", GOOD_ENOUGH_MS)))
        assertFalse(shouldStopCalibration(p("tv", GOOD_ENOUGH_MS + 1)))
        assertFalse(shouldStopCalibration(p("tv", 1_000, ok = false)))
    }

    @Test fun measurementGoesStale() {
        assertTrue(clientIsStale(0, 20_000))
        assertFalse(clientIsStale(20_000, 20_005))
        assertTrue(clientIsStale(20_000, 20_000 + CLIENT_STALE_DAYS + 1))
    }

    @Test fun guardGivesUpAfterConsecutiveFailuresOnly() {
        val g = OverrideGuard()
        assertFalse(g.failed()); assertFalse(g.failed()); g.ok()
        assertFalse(g.failed()); assertFalse(g.failed()); assertTrue(g.failed())
        g.reset(); assertFalse(g.failed())
    }

    @Test fun optionsCarryTheChosenClientOnlyOnTheNormalRung() {
        val normal = ytdlpOptionsFor(Strategy.YTDLP, "best", "/c", "tv")
        assertTrue(normal.contains("--extractor-args" to "youtube:player_client=tv"))
        assertFalse(ytdlpOptionsFor(Strategy.YTDLP, "best", "/c", null).any { it.first == "--extractor-args" })
        assertFalse(ytdlpOptionsFor(Strategy.YTDLP, "best", "/c", "bad name").any { it.first == "--extractor-args" })
        // los respaldos no heredan el cliente elegido: si ese falló, hay que probar otra cosa
        assertFalse(ytdlpOptionsFor(Strategy.YTDLP_COMPAT, "best", "/c", "tv").any { it.first == "--extractor-args" })
        assertTrue(ytdlpOptionsFor(Strategy.YTDLP_ALT, "best", "/c", "tv").contains("--extractor-args" to YT_ALT_CLIENTS))
    }

    @Test fun autoTuneOnlyRunsWhenNeededAndIdle() {
        fun d(enabled: Boolean = true, stale: Boolean = true, ytdlp: Boolean = true, net: Boolean = true, busy: Boolean = false, tries: Int = 0) =
            autoTuneDecision(enabled, stale, ytdlp, net, busy, tries)
        assertEquals(AutoTune.RUN, d())
        assertEquals(AutoTune.STOP, d(enabled = false))
        assertEquals(AutoTune.STOP, d(stale = false))
        assertEquals(AutoTune.STOP, d(ytdlp = false))
        assertEquals(AutoTune.WAIT, d(busy = true))
        assertEquals(AutoTune.WAIT, d(net = false))
        assertEquals(AutoTune.STOP, d(busy = true, tries = 6))
    }
}
