package com.bibliotecayt.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YtdlpTuningTest {
    @Test fun findsAPackagedQuickJs() {
        val files = listOf("libpython.so", "libffmpeg.so", "libqjs.so", "libc++_shared.so")
        assertEquals("quickjs:/data/app/lib/arm64/libqjs.so", pickJsRuntimeArg("/data/app/lib/arm64/", files))
        assertEquals("quickjs:/d/qjs", pickJsRuntimeArg("/d", listOf("qjs", "other")))
    }

    @Test fun ignoresEverythingThatIsNotQuickJs() {
        assertNull(pickJsRuntimeArg("/d", listOf("libpython.so", "libffmpeg.so", "libaria2c.so")))
        assertFalse(looksLikeQuickJs("quickjs.js"))
        assertFalse(looksLikeQuickJs("readme-quickjs.txt"))
        assertTrue(looksLikeQuickJs("libquickjs.so"))
    }

    @Test fun choiceIsStable() {
        val a = pickJsRuntimeArg("/d", listOf("libquickjs.so", "libqjs.so"))
        val b = pickJsRuntimeArg("/d", listOf("libqjs.so", "libquickjs.so"))
        assertEquals(a, b)
    }

    @Test fun readsTheVerboseHeader() {
        val v = "[debug] Command-line config: [...]\n[debug] yt-dlp version stable@2026.06.13\n[debug] Python 3.11.9 (CPython aarch64 64bit)\n" +
            "[debug] JS runtimes: quickjs-2024.1\n[debug] Loaded 1900 extractors\nalgo irrelevante"
        val h = verboseHighlights(v)
        assertTrue(h.any { "yt-dlp version" in it } && h.any { "Python" in it } && h.any { "JS runtimes" in it })
        assertFalse(h.any { "irrelevante" in it })
        assertEquals(true, jsRuntimeDetected(v))
    }

    @Test fun detectsAMissingRuntime() {
        assertEquals(false, jsRuntimeDetected("WARNING: [youtube] No supported JavaScript runtime could be found. Only deno is enabled by default."))
        assertEquals(false, jsRuntimeDetected("[debug] JS runtimes: none"))
        assertNull(jsRuntimeDetected("[debug] nada de eso"))
    }

    @Test fun saysWhereTheTimeGoes() {
        // medido en un teléfono real: arranque 10–16 s, normal 26 s, y un cliente que respondió (aunque sin audio) en 4 s
        val probes = listOf(ClientProbe("android_vr", 4_200, false, "sin URL de audio"), ClientProbe("tv", 6_500, true))
        val d = diagnoseYtdlp(YtStep("a", 15_900, true), YtStep("b", 26_400, true), probes, "tv", true)
        assertTrue(d.any { "carga en frío" in it })
        assertTrue(d.any { "desafío de JavaScript" in it && "es lo que más pesa" in it })
        assertTrue(d.any { "Cliente elegido: tv" in it })
        assertTrue(d.any { "detectó un motor de JavaScript" in it })
    }

    @Test fun saysWhenNothingBeatsTheNormalMethod() {
        val d = diagnoseYtdlp(YtStep("a", 1_500, true), YtStep("b", 9_000, true), listOf(ClientProbe("tv", 8_500, true)), null, true)
        assertTrue(d.any { "se mantiene el método normal" in it })
        assertTrue(d.any { "no es el problema" in it })
    }

    @Test fun noRuntimeAndFailedExtraction() {
        val d = diagnoseYtdlp(YtStep("a", 1_500, true), YtStep("b", 90_000, false, "pasó el tope"), emptyList(), null, false)
        assertTrue(d.any { "falló" in it })
        assertTrue(d.any { "NO encontró ningún motor" in it })
    }

    @Test fun awaitsAnInFlightWarmButNotForever() {
        assertTrue(shouldAwaitWarm(setOf("a"), "a", 1_000))
        assertFalse(shouldAwaitWarm(setOf("a"), "b", 1_000))
        assertFalse(shouldAwaitWarm(setOf("a"), "a", 80_000))
        assertFalse(shouldAwaitWarm(emptySet(), "a", 0))
    }

    @Test fun warmOrderKeepsTheNearestFirstAndSkipsReady() {
        assertEquals(listOf("n1", "n3"), warmOrder(listOf("n1", "n2", "n1", "n3")) { it == "n2" })
        assertTrue(warmOrder(emptyList()) { false }.isEmpty())
    }

    @Test fun poolNeverUsesClientsThatNeedPoToken() {
        assertFalse(RUNG_POOL.any { it.contains("tv_simply") })       // tv_simply exige PO Token (guía de yt-dlp)
        assertFalse("android_vr" in RUNG_POOL)                        // yt-dlp lo sacó de sus clientes por defecto
    }
}
