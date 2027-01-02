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
        // «default» = los clientes de yt-dlp: sin extractor-args; todos los peldaños usan el cliente que se les indica
        assertFalse(ytdlpOptionsFor(Strategy.YTDLP_ALT, "best", "/c", "default").any { it.first == "--extractor-args" })
        assertTrue(ytdlpOptionsFor(Strategy.YTDLP_ALT, "best", "/c", "web_embedded").contains("--extractor-args" to "youtube:player_client=web_embedded"))
        assertTrue(ytdlpOptionsFor(Strategy.YTDLP_COMPAT, "best", "/c", "mweb").contains("--extractor-args" to "youtube:player_client=mweb"))
    }

    @Test fun healthyClientGoesFirstAndFailedOneIsSetAside() {
        val now = 1_000_000_000L
        val h = ClientHealth()
        // sin datos: el elegido por la medición, luego el orden del pool
        assertEquals(listOf("web_embedded", "default", "visionos"), rungClients("web_embedded", h, now))
        // el elegido falla: pasa al final y sale el siguiente
        h.fail("web_embedded", now)
        assertEquals(listOf("default", "visionos", "mweb"), rungClients("web_embedded", h, now + 1))
        // «default» falla (bot): se prueba visionos; los tres peldaños usan clientes distintos
        h.fail("default", now + 2)
        val three = rungClients("web_embedded", h, now + 3)
        assertEquals(3, three.toSet().size); assertEquals("visionos", three.first())
        // un cliente que anduvo hace poco va primero aunque no sea el elegido
        h.ok("tv", now + 4)
        assertEquals("tv", rungClients("web_embedded", h, now + 5).first())
        // el castigo se vence (10 min) y el éxito también (30 min)
        assertEquals(1, h.rank("web_embedded", now + 11 * 60_000L))
        assertEquals(1, h.rank("tv", now + 31 * 60_000L))
    }

    @Test fun botWallIsRecognizedOnlyForThatMessage() {
        assertTrue(looksLikeBotWall("ERROR: [youtube] x: Sign in to confirm you’re not a bot. This helps protect our community"))
        assertTrue(looksLikeBotWall("Sign in to confirm you're not a bot"))
        assertFalse(looksLikeBotWall("This video is private")); assertFalse(looksLikeBotWall(null))
    }

    @Test fun shortYtErrorKeepsOnlyTheErrorLine() {
        val raw = "[debug] Command-line config: ['--no-playlist']\n[debug] yt-dlp version stable\nERROR: [youtube] jNQXAC9IVRw: Sign in to confirm you’re not a bot. Use --cookies\n  File \"x.py\", line 1"
        assertEquals("Sign in to confirm you’re not a bot. Use --cookies", shortYtError(raw))
        assertEquals("boom", shortYtError("boom"))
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
    @Test fun clientHealthCanClearOnNetworkChange() {
        val h = ClientHealth()
        h.fail("visionos", 1_000L)
        assertEquals(2, h.rank("visionos", 2_000L))
        h.clear()
        assertEquals(1, h.rank("visionos", 2_000L))
    }
}
