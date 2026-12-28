package com.bibliotecayt.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EnginePlanTest {
    private val h get() = StrategyHealth()

    @Test fun ytdlpIsTheDefaultEngine() {
        assertEquals(EngineMode.YTDLP, EngineMode.of("ytdlp"))
        assertEquals(EngineMode.YTDLP, EngineMode.of("cualquier cosa"))
        assertEquals(EngineMode.RACE, EngineMode.of("race"))
        assertEquals(EngineMode.INNERTUBE, EngineMode.of("innertube"))
    }

    @Test fun onlyYtdlpNeverUsesInnerTube() {
        val p = ResolvePlan.planFor(EngineMode.YTDLP, h, 0, true)
        assertTrue(p.isNotEmpty())
        assertTrue(p.all { it.strategy.isYtDlp })
        assertEquals(Strategy.YTDLP, p.first().strategy)
    }

    @Test fun ytdlpLadderIsSequentialNotParallel() {
        val p = ResolvePlan.planFor(EngineMode.YTDLP, h, 0, true)
        assertEquals(p.first().delayMs, 0L)
        assertTrue(p.drop(1).all { it.delayMs == ResolvePlan.LAST_RESORT_MS })
    }

    @Test fun onlyYtdlpDoesNothingWhenYtdlpIsNotAllowed() {
        assertTrue(ResolvePlan.planFor(EngineMode.YTDLP, h, 0, false).isEmpty())
    }

    @Test fun innerTubeFirstFallsBackToYtdlpAtTheEnd() {
        val p = ResolvePlan.planFor(EngineMode.INNERTUBE, h, 0, true)
        val firstYt = p.indexOfFirst { it.strategy.isYtDlp }
        assertTrue(firstYt > 0)
        assertTrue(p.take(firstYt).none { it.strategy.isYtDlp })
        assertTrue(p.drop(firstYt).all { it.delayMs == ResolvePlan.LAST_RESORT_MS })
    }

    @Test fun innerTubeFirstWithoutYtdlpOnlyUsesInnerTube() {
        assertTrue(ResolvePlan.planFor(EngineMode.INNERTUBE, h, 0, false).none { it.strategy.isYtDlp })
    }

    @Test fun raceStartsBothEnginesAtOnce() {
        val p = ResolvePlan.planFor(EngineMode.RACE, h, 0, true)
        val starts = p.filter { it.delayMs == 0L }.map { it.strategy }
        assertTrue(starts.any { it.isYtDlp })
        assertTrue(starts.any { !it.isYtDlp })
    }

    @Test fun avoidedStrategiesAreSkippedOrLast() {
        val p = ResolvePlan.planFor(EngineMode.YTDLP, h, 0, true, avoid = setOf(Strategy.YTDLP))
        assertFalse(p.first().strategy == Strategy.YTDLP)
    }

    @Test fun profilesChangeTheOptions() {
        val base = ytdlpOptionsFor(Strategy.YTDLP, "best", "/c")
        val alt = ytdlpOptionsFor(Strategy.YTDLP_ALT, "best", "/c")
        val compat = ytdlpOptionsFor(Strategy.YTDLP_COMPAT, "best", "/c")
        assertFalse(alt.any { it.first == "--extractor-args" })      // sin cliente indicado = los de yt-dlp (el cliente lo decide la salud de cada uno)
        assertFalse(base.any { it.first == "--extractor-args" })
        assertTrue(base.any { it.first == "--cache-dir" })
        assertTrue(compat.any { it.first == "-f" && it.second != base.first { o -> o.first == "-f" }.second })
    }

    @Test fun deadlinesAreBounded() {
        for (m in EngineMode.values()) assertTrue(ResolvePlan.deadlineMs(m) in 30_000L..150_000L)
    }

    @Test fun ytdlpTimeoutAdaptsToThePhone() {
        // sin éxitos recientes (arranque en frío): mucho margen, nunca los 35 s de antes
        assertTrue(ResolvePlan.adaptiveYtTimeoutS(Strategy.YTDLP, emptyList()) >= 100L)
        // teléfono rápido (4 s): el mínimo, no menos
        assertEquals(75L, ResolvePlan.adaptiveYtTimeoutS(Strategy.YTDLP, listOf(4_000L, 5_000L, 4_500L)))
        // teléfono lento (26 s de mediana): el triple, acotado
        assertEquals(78L, ResolvePlan.adaptiveYtTimeoutS(Strategy.YTDLP, listOf(26_000L, 25_000L, 27_000L)))
        assertEquals(150L, ResolvePlan.adaptiveYtTimeoutS(Strategy.YTDLP, listOf(80_000L, 90_000L)))
        // los peldaños de respaldo nunca tienen menos de 60 s
        assertTrue(ResolvePlan.adaptiveYtTimeoutS(Strategy.YTDLP_ALT, listOf(3_000L)) >= 60L)
        // una extracción normal del teléfono lento (26 s) más el arranque en frío entra en el presupuesto total
        assertTrue(ResolvePlan.deadlineMs(EngineMode.YTDLP) >= 120_000L + 25_000L)
    }
}
