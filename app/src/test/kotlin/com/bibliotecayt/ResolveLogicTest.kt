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

    @Test fun brokenStrategyGoesLastAndLate() {
        val h = StrategyHealth()
        h.fail(Strategy.VR, now); h.fail(Strategy.VR, now)
        assertTrue(h.tripped(Strategy.VR, now + 1000))
        val p = ResolvePlan.plan(h, now + 1000, true)
        assertEquals(Strategy.EMBED, p[0].strategy)
        assertEquals(0L, p[0].delayMs)
        assertEquals(Strategy.VR, p.last().strategy)
        assertTrue(p.last().delayMs >= ResolvePlan.YTDLP_AFTER_MS)
        // los retardos nunca disminuyen
        assertEquals(p.map { it.delayMs }, p.map { it.delayMs }.sorted())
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

    @Test fun singleFailureDoesNotTrip() {
        val h = StrategyHealth(); h.fail(Strategy.VR, now)
        assertFalse(h.tripped(Strategy.VR, now))
    }

    @Test fun allDownStillHasAPlan() {
        val h = StrategyHealth()
        for (s in Strategy.values()) { h.fail(s, now); h.fail(s, now) }
        val p = ResolvePlan.plan(h, now + 1, true)
        assertEquals(3, p.size); assertEquals(0L, p[0].delayMs)
    }

    @Test fun probeSkippedAfterStreakAndForYtDlp() {
        val h = StrategyHealth()
        assertTrue(ResolvePlan.shouldProbe(h, Strategy.VR))
        repeat(5) { h.ok(Strategy.VR) }
        assertFalse(ResolvePlan.shouldProbe(h, Strategy.VR))
        h.fail(Strategy.VR, now)
        assertTrue(ResolvePlan.shouldProbe(h, Strategy.VR))
        assertFalse(ResolvePlan.shouldProbe(h, Strategy.YTDLP))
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
}
