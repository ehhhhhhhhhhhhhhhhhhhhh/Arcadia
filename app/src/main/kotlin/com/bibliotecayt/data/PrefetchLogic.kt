package com.bibliotecayt.data

/*
 * Precarga y caché de audio (parte pura: sin Android, se prueba en la JVM).
 *
 * Diseño 6.4:
 *  - Precarga y reproducción usan SIEMPRE la misma clave de caché ([mediaCacheKey]) y el mismo CacheDataSource, así que lo que baja
 *    una lo lee la otra y nunca se descarga dos veces el mismo tramo.
 *  - Los «25 segundos» son el objetivo INICIAL de la precarga de la canción siguiente (su cabecera); nunca un límite de reproducción:
 *    cuando suena, el propio reproductor sigue pidiendo y guardando el resto con el buffer grande ([bufferPlan]).
 *  - Un tramo parcial jamás se toma por una canción completa: solo se la da por entera cuando lo guardado cubre el largo real ([isComplete]).
 */

enum class PrefetchMode(val id: String, val label: String) {
    SMART("smart", "Precarga inteligente"), FULL("full", "Precargar canción completa");
    companion object { fun of(id: String?): PrefetchMode = values().firstOrNull { it.id == id } ?: SMART }
}

/** Bytes por segundo que se usan para calcular la cabecera: por encima del audio real (192 kbps) para no quedarse corto. */
const val HEAD_BYTES_PER_SEC = 24_000L
/** Cabecera del contenedor (índices, metadatos) que hace falta además del audio. */
const val HEAD_EXTRA_BYTES = 96L * 1024

fun headBytes(seconds: Int): Long = seconds.coerceIn(5, 120) * HEAD_BYTES_PER_SEC + HEAD_EXTRA_BYTES

/** Clave única de caché de una canción: la misma para precargar, reproducir, comprobar y borrar. */
fun mediaCacheKey(videoId: String, quality: String): String = "ytstream:$videoId#$quality"

/** Inversa de [mediaCacheKey]: el id de video de una clave de caché de Arcadia (null si no es una). */
fun videoIdOfCacheKey(key: String): String? {
    if (!key.startsWith("ytstream:")) return null
    val id = key.removePrefix("ytstream:").substringBefore('#')
    return id.takeIf { it.length == 11 }
}

/** ¿Lo guardado cubre toda la canción? (largo real conocido y bytes contiguos desde el principio) */
fun isComplete(contentLength: Long, cachedFromStart: Long): Boolean = contentLength > 0 && cachedFromStart >= contentLength

/** ¿La cabecera pedida ya está lista? (o la canción es más corta que la cabecera y está entera) */
fun headReady(cachedFromStart: Long, wanted: Long, contentLength: Long): Boolean =
    cachedFromStart >= wanted || isComplete(contentLength, cachedFromStart)

// ---------------- buffer del reproductor ----------------
data class BufferPlan(val minMs: Int, val maxMs: Int, val startMs: Int, val rebufferMs: Int)

/**
 * Buffer de ExoPlayer. «Progresivo»: sigue pidiendo y guardando la canción entera mientras suena (4–8 min por delante; el audio
 * comprimido pesa unos pocos MB). Así un problema posterior con el enlace casi nunca llega a oírse. Con ahorro de datos se acota a 60 s.
 */
fun bufferPlan(progressive: Boolean): BufferPlan =
    if (progressive) BufferPlan(240_000, 480_000, 1_500, 4_000) else BufferPlan(25_000, 60_000, 1_500, 4_000)

// ---------------- decisiones de precarga ----------------
data class PrefetchEnv(
    val enabled: Boolean,
    val modeAllows: Boolean,        // el modo de consumo permite precargar
    val metered: Boolean,
    val wifiOnly: Boolean,
    val powerSave: Boolean,
    val freeBytes: Long,
    val cacheLimitBytes: Long,
    val cacheUsedBytes: Long
)

const val MIN_FREE_BYTES = 300L * 1024 * 1024

/** Precarga de la cabecera (25 s): barata, se hace siempre que esté activada y permitida. */
fun headPrefetchAllowed(e: PrefetchEnv): Boolean =
    e.enabled && e.modeAllows && !(e.wifiOnly && e.metered) && e.freeBytes > MIN_FREE_BYTES / 3

/** Precarga de la canción completa: además cuida almacenamiento, batería y que quepa en la caché. */
fun fullPrefetchAllowed(e: PrefetchEnv, expectedBytes: Long = 12L * 1024 * 1024): Boolean =
    headPrefetchAllowed(e) && !e.powerSave && e.freeBytes > MIN_FREE_BYTES &&
        e.cacheLimitBytes - e.cacheUsedBytes > expectedBytes * 2

// ---------------- estado de la precarga por canción ----------------
enum class PrefetchPhase { IDLE, RESOLVING, HEAD, FULL, DONE_HEAD, DONE_FULL, FAILED, CANCELED }

/** Lleva los intentos de precarga por canción: pocos reintentos, con espera creciente, para no insistir sobre algo que no anda. */
class PrefetchBook(private val maxAttempts: Int = 3) {
    private class Entry(var attempts: Int = 0, var lastFailAt: Long = 0L, var phase: PrefetchPhase = PrefetchPhase.IDLE)
    private val m = HashMap<String, Entry>()

    @Synchronized fun phase(id: String): PrefetchPhase = m[id]?.phase ?: PrefetchPhase.IDLE
    @Synchronized fun set(id: String, p: PrefetchPhase) { m.getOrPut(id) { Entry() }.phase = p }
    @Synchronized fun attempts(id: String) = m[id]?.attempts ?: 0

    /** ¿Se puede (re)intentar ahora? Una canción ya lista o en curso no se repite. */
    @Synchronized fun canStart(id: String, wantFull: Boolean, now: Long): Boolean {
        val e = m[id] ?: return true
        if (e.phase == PrefetchPhase.DONE_FULL) return false
        if (e.phase == PrefetchPhase.DONE_HEAD && !wantFull) return false
        if (e.phase == PrefetchPhase.RESOLVING || e.phase == PrefetchPhase.HEAD || e.phase == PrefetchPhase.FULL) return false
        if (e.phase == PrefetchPhase.FAILED) {
            if (e.attempts >= maxAttempts) return false
            if (now - e.lastFailAt < retryDelayMs(e.attempts)) return false
        }
        return true
    }

    @Synchronized fun failed(id: String, now: Long) { val e = m.getOrPut(id) { Entry() }; e.attempts++; e.lastFailAt = now; e.phase = PrefetchPhase.FAILED }
    @Synchronized fun reset(id: String) { m.remove(id) }
    @Synchronized fun clear() = m.clear()
    @Synchronized fun summary(): String = m.entries.groupBy { it.value.phase }.entries.joinToString(", ") { "${it.key.name.lowercase()}=${it.value.size}" }

    companion object { fun retryDelayMs(attempts: Int): Long = when { attempts <= 1 -> 15_000L; attempts == 2 -> 60_000L; else -> 300_000L } }
}

// ---------------- guarda de formato ----------------
/** Identificador del formato (itag) de una URL de audio de YouTube. */
fun itagOf(url: String): String? = Regex("[?&]itag=(\\d{1,4})").find(url)?.groupValues?.get(1)

enum class FormatVerdict { FIRST, SAME, CHANGED }

/**
 * La caché guarda bytes de UN formato por canción. Si una URL nueva (otra vía, otro peldaño de yt-dlp) trae otro formato, mezclar sus
 * bytes con los ya guardados daría audio corrupto: se detecta aquí y se limpia esa canción antes de usarla.
 */
class FormatGuard(private val max: Int = 200) {
    private val m = object : LinkedHashMap<String, String>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean = size > max
    }
    @Synchronized fun verify(key: String, itag: String?): FormatVerdict {
        if (itag == null) return FormatVerdict.SAME            // sin dato no se puede afirmar un cambio
        val old = m[key]
        m[key] = itag
        return when { old == null -> FormatVerdict.FIRST; old == itag -> FormatVerdict.SAME; else -> FormatVerdict.CHANGED }
    }
    @Synchronized fun forget(key: String) { m.remove(key) }
    @Synchronized fun encode(): String = m.entries.joinToString("\n") { it.key + "\t" + it.value }
    @Synchronized fun restore(text: String) {
        for (line in text.lineSequence()) { val p = line.split('\t'); if (p.size == 2 && p[0].startsWith("ytstream:") && p[1].all { it.isDigit() }) m[p[0]] = p[1] }
    }
}
