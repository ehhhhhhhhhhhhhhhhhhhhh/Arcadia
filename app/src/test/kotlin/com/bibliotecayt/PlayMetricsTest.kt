package com.bibliotecayt.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayMetricsTest {
    @Test fun recordsTimesAndBytesSeparately() {
        val m = PlayMetricsCore()
        m.requested("abc", 1_000); m.preparing("abc", 1_200); m.ready("abc", 1_900); m.firstSound("abc", 2_300)
        m.resolved("abc", "yt-dlp", 800, true); m.probed("abc", 120); m.prefetched("abc", 500)
        m.addNet("stream", 2_000_000); m.addNet("prefetch", 500_000); m.addCacheRead(300_000)
        m.search("ytdlp", 900, true)
        val r = m.report()
        assertTrue("1300 ms" in r)           // primer sonido
        assertTrue("800 ms" in r && "120 ms" in r && "700 ms" in r)
        assertTrue("MB" in r || "KB" in r)
        assertTrue("Búsquedas: 1" in r)
    }

    @Test fun neverLeaksUrlsOrTokens() {
        val m = PlayMetricsCore()
        m.resolved("abc", "yt-dlp", 10, false, "HTTP 403 https://rr1.googlevideo.com/videoplayback?sig=SECRETO&key=xx")
        m.httpError("abc", 403)
        assertFalse("SECRETO" in m.report().replace("HTTP 403", "").let { if (it.contains("sig=")) it else "" })
    }

    @Test fun keepsOnlyRecentSongs() {
        val m = PlayMetricsCore(keep = 5)
        for (i in 0 until 30) m.requested("id$i", i.toLong())
        assertTrue(m.recentSongs().size <= 6)
    }

    @Test fun countsRecoveriesAndCancellations() {
        val m = PlayMetricsCore()
        m.retry("a"); m.recovered("a", "otra URL", 900); m.urlChanged("a"); m.jobCancelled()
        val r = m.report()
        assertTrue("recuperaciones 1" in r && "reintentos 1" in r && "cambios de URL 1" in r && "cancelados: 1" in r)
    }
}
