package com.bibliotecayt.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class YtPluginTest {
    private val day = 24L * 3600_000
    private val now = 100 * day

    @Test fun pluginSetsTheFlagAndNeverThrows() {
        assertTrue("_ENABLE_PREPROCESSED_PLAYER_CACHE = True" in PLUGIN_SOURCE)
        assertTrue(PLUGIN_SOURCE.contains("try:") && PLUGIN_SOURCE.contains("except Exception:"))        // falla en silencio
        // estructura que exige yt-dlp: <carpeta de plugins>/<paquete>/yt_dlp_plugins/extractor/<módulo>.py, sin __init__.py
        assertTrue(PLUGIN_REL_PATH.matches(Regex("[a-z]+/yt_dlp_plugins/extractor/[a-z_]+\\.py")))
    }

    @Test fun warmOnlyWithARecentNonTrivialFile() {
        assertFalse(solverCacheWarm(emptyList(), now))
        assertTrue(solverCacheWarm(listOf(CacheFile("a", 4_950_000, now - day)), now))
        assertFalse(solverCacheWarm(listOf(CacheFile("a", 4_950_000, now - 3 * day)), now))     // puede haber un reproductor nuevo
        assertFalse(solverCacheWarm(listOf(CacheFile("a", 10, now - 1)), now))                  // archivo vacío o cortado
    }

    @Test fun pruneKeepsTheNewestAndDropsOldOnes() {
        val files = (0..6).map { CacheFile("f$it", 5_000_000, now - it * day) }                 // f0 nuevo … f6 de hace 6 días
        assertEquals(listOf("f4", "f5", "f6"), solverCachePrune(files, now))                    // solo se conservan 4
        assertEquals(listOf("old"), solverCachePrune(listOf(CacheFile("new", 5_000_000, now), CacheFile("old", 5_000_000, now - 9 * day)), now))
        assertTrue(solverCachePrune(emptyList(), now).isEmpty())
    }
}
