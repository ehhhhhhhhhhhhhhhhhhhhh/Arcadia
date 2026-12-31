package com.bibliotecayt

import com.bibliotecayt.data.*
import org.junit.Assert.*
import org.junit.Test

class ResolveLogicTest {
    private val now = 1_000_000L

    @Test fun healthyPlanIsStaggered() {
        val p = ResolvePlan.plan(StrategyHealth(), now, true)
        assertEquals(listOf(Strategy.VR, Strategy.EMBED, Strategy.YTDLP), p.map { it.strategy })
        assertEquals(0L, p[0].delayMs)
        assertEquals(ResolvePlan.SECOND_AFTER_MS, p[1].delayMs)
        assertEquals(ResolvePlan.YTDLP_AFTER_MS, p[2].delayMs)
    }

    @Test fun prefetchNeverUsesYtDlp() {
        val p = ResolvePlan.plan(StrategyHealth(), now, false)
        assertEquals(listOf(Strategy.VR, Strategy.EMBED), p.map { it.strategy })
    }

    @Test fun brokenStrategiesAreNotLaunchedAutomatically() {
        val h = StrategyHealth()
        for (st in listOf(Strategy.VR, Strategy.EMBED)) { h.fail(st, now); h.fail(st, now) }
        val p = ResolvePlan.plan(h, now + 1000, true)
        assertEquals(Strategy.YTDLP, p[0].strategy); assertEquals(0L, p[0].delayMs)
        // las caídas quedan al final y NUNCA las dispara el reloj (solo si todo lo anterior falló)
        assertEquals(listOf(Strategy.VR, Strategy.EMBED), p.drop(1).map { it.strategy })
        assertTrue(p.drop(1).all { it.delayMs >= ResolvePlan.LAST_RESORT_MS })
    }

    @Test fun cooldownGrowsAndIsCapped() {
        val h = StrategyHealth()
        assertEquals(0L, h.cooldownMs(Strategy.VR))
        repeat(2) { h.fail(Strategy.VR, now) }
        assertEquals(StrategyHealth.TRIP_COOLDOWN_MS, h.cooldownMs(Strategy.VR))
        repeat(2) { h.fail(Strategy.VR, now) }
        assertEquals(StrategyHealth.TRIP_COOLDOWN_MS * 4, h.cooldownMs(Strategy.VR))
        repeat(40) { h.fail(Strategy.VR, now) }
        assertEquals(StrategyHealth.MAX_COOLDOWN_MS, h.cooldownMs(Strategy.VR))
        assertTrue(h.tripped(Strategy.VR, now + 5 * 3_600_000L))
        assertFalse(h.tripped(Strategy.VR, now + 6 * 3_600_000L + 1))     // pasado el máximo se vuelve a probar
    }

    @Test fun healthSurvivesRestart() {
        val h = StrategyHealth()
        repeat(19) { h.fail(Strategy.VR, now) }; repeat(19) { h.fail(Strategy.EMBED, now) }; h.ok(Strategy.YTDLP)
        val h2 = StrategyHealth(); h2.restore(h.export(), now + 60_000)
        assertTrue(h2.tripped(Strategy.VR, now + 60_000)); assertTrue(h2.tripped(Strategy.EMBED, now + 60_000))
        assertFalse(h2.tripped(Strategy.YTDLP, now + 60_000))
        assertEquals(Strategy.YTDLP, ResolvePlan.plan(h2, now + 60_000, true)[0].strategy)
        // basura y relojes raros se ignoran
        val h3 = StrategyHealth(); h3.restore("x;VR,abc,1;VR,3,99999999999999;EMBED,-1,5", now)
        assertFalse(h3.tripped(Strategy.VR, now)); assertEquals(0, h3.consecutiveFails(Strategy.EMBED))
    }

    @Test fun ytdlpOptionsNeverForceAClient() {
        for (q in listOf("low", "normal", "high")) {
            val o = ytdlpOptions(q, "/data/cache/ytdlp")
            assertTrue(o.none { it.first == "--extractor-args" || (it.second ?: "").contains("player_client") })
            assertEquals("/data/cache/ytdlp", o.first { it.first == "--cache-dir" }.second)
            assertTrue(o.first { it.first == "-f" }.second!!.contains("audio"))
        }
        assertTrue(ytdlpOptions("low", "x").first { it.first == "-f" }.second!!.startsWith("worstaudio"))
    }

    @Test fun batchOutputParsing() {
        val out = """
            WARNING: algo
            dQw4w9WgXcQ|https://rr1.googlevideo.com/videoplayback?expire=1&x=y
            basura sin formato
            abcdefghijk|http://inseguro.example/a
            AAAAAAAAAAA|https://rr2.googlevideo.com/videoplayback?a=b
            dQw4w9WgXcQ|https://duplicado/otra
            corto|https://x/y
        """.trimIndent()
        val m = parseBatchOutput(out)
        assertEquals(listOf("dQw4w9WgXcQ", "AAAAAAAAAAA"), m.keys.toList())
        assertTrue(m["dQw4w9WgXcQ"]!!.contains("rr1"))
        assertTrue(parseBatchOutput("").isEmpty())
    }

    @Test fun expiryFromUrl() {
        val n = 1_700_000_000_000L
        val exp = (n / 1000) + 21_600
        assertEquals(exp * 1000 - 5 * 60_000L, urlExpiryMs("https://x/videoplayback?a=1&expire=$exp&b=2", n))
        assertEquals(n + 4 * 3_600_000L, urlExpiryMs("https://x/videoplayback?a=1", n))
        assertEquals(n + 4 * 3_600_000L, urlExpiryMs("https://x/videoplayback?expire=${n / 1000 - 100}", n))   // ya vencida: se ignora
    }

    @Test fun aheadIdsPicksNextStreamingOnes() {
        val q = listOf("12", "yt:AAAAAAAAAAA", "7", "yt:BBBBBBBBBBB", "yt:CCCCCCCCCCC", "yt:BBBBBBBBBBB")
        assertEquals(listOf("AAAAAAAAAAA", "BBBBBBBBBBB"), aheadIds(q, 0, 2) { false })
        assertEquals(listOf("BBBBBBBBBBB", "CCCCCCCCCCC"), aheadIds(q, 0, 2) { it == "AAAAAAAAAAA" })
        assertEquals(listOf("CCCCCCCCCCC"), aheadIds(q, 3, 2) { it == "BBBBBBBBBBB" })
        assertTrue(aheadIds(q, 5, 3) { false }.isEmpty())
        assertTrue(aheadIds(emptyList(), 0, 3) { false }.isEmpty())
    }

    @Test fun breakerClosesAfterCooldownAndOnSuccess() {
        val h = StrategyHealth()
        h.fail(Strategy.EMBED, now); h.fail(Strategy.EMBED, now)
        assertTrue(h.tripped(Strategy.EMBED, now + 1))
        assertFalse(h.tripped(Strategy.EMBED, now + StrategyHealth.TRIP_COOLDOWN_MS + 1))
        h.ok(Strategy.EMBED)
        assertFalse(h.tripped(Strategy.EMBED, now + 1))
        assertEquals(0, h.consecutiveFails(Strategy.EMBED))
    }

    @Test fun strategyHealthCanResetAfterNetworkChange() {
        val h = StrategyHealth()
        h.fail(Strategy.VR, now); h.fail(Strategy.VR, now)
        assertTrue(h.tripped(Strategy.VR, now + 1))
        h.reset()
        assertFalse(h.tripped(Strategy.VR, now + 1))
        assertEquals(0, h.consecutiveFails(Strategy.VR))
        assertEquals(0, h.okStreak(Strategy.VR))
    }

    @Test fun singleFailureDoesNotTrip() {
        val h = StrategyHealth(); h.fail(Strategy.VR, now)
        assertFalse(h.tripped(Strategy.VR, now))
    }

    @Test fun allDownStillHasAPlan() {
        val h = StrategyHealth()
        for (s in Strategy.values()) { h.fail(s, now); h.fail(s, now) }
        val p = ResolvePlan.plan(h, now + 1, true)
        assertEquals(3, p.size); assertEquals(0L, p[0].delayMs)
        assertEquals(p.map { it.delayMs }, p.map { it.delayMs }.sorted())
    }

    @Test fun probeSkippedAfterStreakAndForYtDlp() {
        val h = StrategyHealth()
        assertTrue(ResolvePlan.shouldProbe(h, Strategy.VR))
        repeat(5) { h.ok(Strategy.VR) }
        assertFalse(ResolvePlan.shouldProbe(h, Strategy.VR))
        h.fail(Strategy.VR, now)
        assertTrue(ResolvePlan.shouldProbe(h, Strategy.VR))
        assertTrue(ResolvePlan.shouldProbe(h, Strategy.YTDLP))     // 6.4: la URL de yt-dlp siempre se valida
    }

    @Test fun avoidedStrategyGoesLastButStaysAvailable() {
        val p = ResolvePlan.plan(StrategyHealth(), now, true, setOf(Strategy.VR))
        assertEquals(Strategy.EMBED, p[0].strategy); assertEquals(0L, p[0].delayMs)
        assertEquals(Strategy.VR, p.last().strategy)
        val only = ResolvePlan.plan(StrategyHealth(), now, false, setOf(Strategy.VR, Strategy.EMBED))
        assertEquals(2, only.size); assertEquals(0L, only[0].delayMs)      // nunca se queda sin vías
        assertEquals(listOf(Strategy.VR, Strategy.EMBED, Strategy.YTDLP), ResolvePlan.plan(StrategyHealth(), now, true, emptySet()).map { it.strategy })
    }

    @Test fun probeVerdicts() {
        assertEquals(ProbeVerdict.GOOD, probeVerdict(206, "audio/mp4", false))
        assertEquals(ProbeVerdict.BAD, probeVerdict(403, "text/html", false))
        assertEquals(ProbeVerdict.BAD, probeVerdict(404, null, false))
        assertEquals(ProbeVerdict.INCONCLUSIVE, probeVerdict(null, null, true))      // tiempo agotado
        assertEquals(ProbeVerdict.INCONCLUSIVE, probeVerdict(429, null, false))
        assertEquals(ProbeVerdict.INCONCLUSIVE, probeVerdict(503, null, false))
        assertEquals(ProbeVerdict.BAD, probeVerdict(null, null, false))              // sin respuesta y sin timeout: error de red
        assertEquals(ProbeVerdict.BAD, probeVerdict(200, "text/html", false))
    }

    @Test fun aliveCheck() {
        assertTrue(urlLooksAlive(206, "audio/mp4"))
        assertTrue(urlLooksAlive(200, "audio/webm"))
        assertTrue(urlLooksAlive(206, null))
        assertFalse(urlLooksAlive(403, "text/html"))
        assertFalse(urlLooksAlive(200, "text/html"))
        assertFalse(urlLooksAlive(404, "audio/mp4"))
        assertFalse(urlLooksAlive(429, null))
        assertFalse(urlLooksAlive(503, null))
    }

    @Test fun urlCacheRoundTripAndFilters() {
        val e = listOf(
            UrlCacheStore.Entry("a#high", "https://x/a?expire=1", now + 3_600_000, now - 60_000),
            UrlCacheStore.Entry("b#high", "https://x/b", now + 60_000, now - 1000),                     // vence pronto
            UrlCacheStore.Entry("c#high", "https://x/c", now + 3_600_000, now - 30 * 60_000),           // vieja
            UrlCacheStore.Entry("d#high", "http://x/d", now + 3_600_000, now - 1000),                   // no https
        )
        val back = UrlCacheStore.decode(UrlCacheStore.encode(e), now)
        assertEquals(listOf("a#high"), back.map { it.key })
        assertEquals("https://x/a?expire=1", back[0].url)
    }

    @Test fun urlCacheIgnoresGarbageAndCaps() {
        assertTrue(UrlCacheStore.decode("basura\n\n\t\t\t\nx\tNaN\t1\thttps://q", now).isEmpty())
        val many = (1..200).map { UrlCacheStore.Entry("k$it#high", "https://x/$it", now + 3_600_000, now - it.toLong()) }
        assertEquals(UrlCacheStore.MAX_ENTRIES, UrlCacheStore.encode(many).lines().size)
    }

    @Test fun statsReport() {
        ResolveStats.reset()
        assertTrue(ResolveStats.report().contains("todavía"))
        ResolveStats.record(Strategy.VR, true, 600); ResolveStats.record(Strategy.VR, true, 400)
        ResolveStats.record(Strategy.EMBED, false, 0, "HTTP 403")
        val r = ResolveStats.report()
        assertTrue(r.contains("2 bien")); assertTrue(r.contains("media 500 ms")); assertTrue(r.contains("HTTP 403"))
        ResolveStats.reset()
    }

    @Test fun friendlyLinkErrorHidesTheBotWallEssay() {
        val raw = "ERROR: [youtube] abc: Sign in to confirm you're not a bot. Use --cookies-from-browser or --cookies for the authentication. See https://github.com/yt-dlp/yt-dlp/wiki/FAQ"
        val msg = friendlyLinkError(raw)
        assertTrue("robot" in msg && "cookies" !in msg && msg.length < 260)
        assertTrue(friendlyLinkError("ERROR: Private video. Sign in if you've been granted access").contains("restricciones"))
        assertEquals("No se pudo leer el link.", friendlyLinkError("  "))
        assertTrue(friendlyLinkError("ERROR: Unsupported URL: x\nmás texto").startsWith("Unsupported URL"))
    }
}
