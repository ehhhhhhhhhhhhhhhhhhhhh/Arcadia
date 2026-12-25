package com.bibliotecayt.data

/*
 * Mediciones internas de la reproducción (puro: se prueba en la JVM). Sirven para ver DÓNDE se pierde el tiempo:
 * búsqueda, extracción, validación de la URL, preparación del reproductor, primer sonido, precarga, bytes, errores y recuperaciones.
 * Solo en memoria. No guarda URL, tokens ni nada privado: únicamente el id público del video, nombres de estrategia y números.
 */
class PlayMetricsCore(private val keep: Int = 20) {
    class Song(val id: String) {
        var strategy = ""; var resolveMs = -1L; var probeMs = -1L
        var readyMs = -1L; var firstSoundMs = -1L; var prefetchMs = -1L
        var urlChanges = 0; var recoveries = 0; var retries = 0; var httpErrors = 0
        var lastError = ""; var lastRecovery = ""
        var requestedAt = 0L; var preparedAt = 0L
    }

    private val songs = LinkedHashMap<String, Song>()
    private var searches = 0; private var searchFails = 0; private var searchMsSum = 0L; private var lastSearch = ""
    var netStreamBytes = 0L; private set
    var netPrefetchBytes = 0L; private set
    var cacheReadBytes = 0L; private set
    var cancelledJobs = 0; private set
    private var prefetchState = "(sin datos)"
    @Volatile var ytdlpDiag: String = ""

    private fun song(id: String): Song = songs.getOrPut(id) { Song(id) }.also { s ->
        if (songs.size > keep) songs.remove(songs.keys.first())
    }

    @Synchronized fun requested(id: String, now: Long) { song(id).also { it.requestedAt = now; it.firstSoundMs = -1; it.readyMs = -1 } }
    @Synchronized fun search(engine: String, ms: Long, ok: Boolean) {
        searches++; if (!ok) searchFails++ else searchMsSum += ms
        lastSearch = "$engine ${if (ok) "bien" else "falló"} en $ms ms"
    }
    @Synchronized fun resolved(id: String, strategy: String, ms: Long, ok: Boolean, error: String? = null) {
        val s = song(id)
        if (ok) { s.strategy = strategy; s.resolveMs = ms } else s.lastError = (error ?: "").take(80)
    }
    @Synchronized fun probed(id: String, ms: Long) { song(id).probeMs = ms }
    @Synchronized fun urlChanged(id: String) { song(id).urlChanges++ }
    @Synchronized fun preparing(id: String, now: Long) { song(id).preparedAt = now }
    @Synchronized fun ready(id: String, now: Long) { val s = song(id); if (s.readyMs < 0 && s.preparedAt > 0) s.readyMs = now - s.preparedAt }
    @Synchronized fun firstSound(id: String, now: Long) { val s = song(id); if (s.firstSoundMs < 0 && s.requestedAt > 0) s.firstSoundMs = now - s.requestedAt }
    @Synchronized fun httpError(id: String, code: Int) { val s = song(id); s.httpErrors++; s.lastError = "HTTP $code" }
    @Synchronized fun retry(id: String) { song(id).retries++ }
    @Synchronized fun recovered(id: String, strategy: String, ms: Long) { val s = song(id); s.recoveries++; s.lastRecovery = "$strategy en $ms ms" }
    @Synchronized fun prefetched(id: String, ms: Long) { song(id).prefetchMs = ms }
    @Synchronized fun addNet(module: String, bytes: Long) { if (module == "prefetch") netPrefetchBytes += bytes else if (module == "stream") netStreamBytes += bytes }
    @Synchronized fun addCacheRead(bytes: Long) { cacheReadBytes += bytes }
    @Synchronized fun jobCancelled() { cancelledJobs++ }
    @Synchronized fun prefetchState(s: String) { prefetchState = s }

    @Synchronized fun recentSongs(): List<Song> = songs.values.toList()

    @Synchronized fun report(): String {
        val sb = StringBuilder()
        sb.append("Búsquedas: $searches (${searchFails} fallos)")
        if (searches - searchFails > 0) sb.append(", media ${searchMsSum / (searches - searchFails)} ms")
        if (lastSearch.isNotEmpty()) sb.append(" · última: $lastSearch")
        sb.append("\nDatos: reproducción ${kb(netStreamBytes)} · precarga ${kb(netPrefetchBytes)} · leído de la caché ${kb(cacheReadBytes)}")
        sb.append("\nPrecarga: $prefetchState · trabajos cancelados: $cancelledJobs")
        if (ytdlpDiag.isNotEmpty()) sb.append("\n\nDiagnóstico de yt-dlp:\n").append(ytdlpDiag)
        if (songs.isEmpty()) sb.append("\n(todavía no sonó ninguna canción en esta sesión)")
        for (s in songs.values.toList().takeLast(8)) {
            sb.append("\n• ${s.id}: ")
            sb.append("extracción ${ms(s.resolveMs)}${if (s.strategy.isNotEmpty()) " (${s.strategy})" else ""}")
            sb.append(" · validación ${ms(s.probeMs)} · reproductor listo ${ms(s.readyMs)} · primer sonido ${ms(s.firstSoundMs)} · precarga ${ms(s.prefetchMs)}")
            sb.append(" · reintentos ${s.retries} · cambios de URL ${s.urlChanges} · recuperaciones ${s.recoveries} · errores HTTP ${s.httpErrors}")
            if (s.lastRecovery.isNotEmpty()) sb.append(" · última recuperación: ${s.lastRecovery}")
            if (s.lastError.isNotEmpty()) sb.append(" · último error: ${s.lastError}")
        }
        return sb.toString()
    }

    @Synchronized fun reset() { songs.clear(); searches = 0; searchFails = 0; searchMsSum = 0; lastSearch = ""; netStreamBytes = 0; netPrefetchBytes = 0; cacheReadBytes = 0; cancelledJobs = 0; prefetchState = "(sin datos)" }

    private fun ms(v: Long) = if (v < 0) "—" else "$v ms"
    private fun kb(b: Long) = if (b < 1024 * 1024) "${b / 1024} KB" else String.format(java.util.Locale.US, "%.1f MB", b / 1048576.0)
}

/** Instancia única de la app. */
val playMetrics = PlayMetricsCore()
