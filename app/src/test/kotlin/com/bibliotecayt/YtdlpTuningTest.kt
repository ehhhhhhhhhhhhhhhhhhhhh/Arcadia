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
        val slowStart = diagnoseYtdlp(YtStep("a", 9_000, true), YtStep("b", 20_000, true), YtStep("c", 18_000, true), true)
        assertTrue(slowStart.any { "tarda 9 s solo en iniciar" in it })
        val js = diagnoseYtdlp(YtStep("a", 1_500, true), YtStep("b", 26_000, true), YtStep("c", 6_000, true), true)
        assertTrue(js.any { "JavaScript es lo que más pesa" in it })
        val noRuntime = diagnoseYtdlp(YtStep("a", 1_500, true), YtStep("b", 26_000, true), null, false)
        assertTrue(noRuntime.any { "NO encontró ningún motor" in it })
        val failed = diagnoseYtdlp(YtStep("a", 1_500, true), YtStep("b", 90_000, false, "pasó el tope"), YtStep("c", 5_000, false, "x"), null)
        assertTrue(failed.any { "falló" in it })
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

    @Test fun alternativeClientsNeedNoPoToken() {
        assertFalse("tv_simply" in YT_ALT_CLIENTS)          // tv_simply exige PO Token (guía de yt-dlp)
        assertTrue("android_vr" in YT_ALT_CLIENTS)
    }
}
