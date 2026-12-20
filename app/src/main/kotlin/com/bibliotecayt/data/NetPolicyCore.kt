package com.bibliotecayt.data

/*
 * Reglas de red de Arcadia (parte pura: no depende de Android, así se puede probar en la JVM).
 *
 * Idea: TODA conexión de la app pasa por una "función" (NetFeature). Cada función tiene una regla
 * (siempre / solo Wi-Fi / nunca). La regla sale del modo de consumo elegido y el usuario puede
 * pisarla función por función. Si una regla no permite la conexión, NO se hace la petición.
 */

enum class NetFeature(val id: String, val label: String, val detail: String) {
    SEARCH("search", "Búsqueda y exploración", "Buscar canciones, álbumes y artistas en YouTube Music."),
    STREAM("stream", "Escuchar en la nube", "Reproducir canciones que todavía no descargaste."),
    PREFETCH("prefetch", "Precarga de la siguiente canción", "Baja los primeros segundos de lo que viene para que saltar sea instantáneo."),
    IMAGES("images", "Portadas y fotos", "Imágenes de canciones, álbumes y artistas que se muestran en pantalla."),
    LYRICS("lyrics", "Letras (LRCLIB)", "Buscar la letra de una canción en lrclib.net."),
    COVERS("covers", "Guardar portadas", "Bajar la portada al descargar o completar datos."),
    META("meta", "Datos de las canciones", "Álbum, año y género desde YouTube e iTunes."),
    DISCOVER("discover", "Radios y recomendaciones", "Canciones parecidas, mixes y descubrimiento de artistas."),
    ARTISTS("artists", "Perfiles de artistas", "Foto, biografía y discografía de un artista."),
    DOWNLOADS("downloads", "Descargas", "Bajar canciones y videos al celular."),
    UPDATES("updates", "Actualizar el motor de descarga", "Buscar una versión nueva de yt-dlp en GitHub."),
    APP_UPDATE("appupdate", "Actualizar Arcadia", "Buscar versiones nuevas de Arcadia en GitHub (un archivo de pocos KB, como mucho dos veces por día)."),
    SPOTIFY("spotify", "Importar desde Spotify", "Leer una lista pública de Spotify por su enlace.");

    companion object {
        fun byId(id: String): NetFeature? = values().firstOrNull { it.id == id }
    }
}

enum class NetRule(val id: String, val label: String) {
    AUTO("auto", "Según el modo"),
    ANY("any", "Wi-Fi y datos móviles"),
    WIFI("wifi", "Solo con Wi-Fi"),
    NEVER("never", "Nunca");

    companion object {
        fun byId(id: String): NetRule? = values().firstOrNull { it.id == id }
    }
}

enum class PowerMode(val id: String, val label: String, val summary: String) {
    NORMAL("normal", "Normal", "Todas las funciones, con las optimizaciones de siempre."),
    PERFORMANCE("performance", "Ultra rendimiento", "Menos efectos visuales y sin precargas ni procesos secundarios. Lo esencial funciona igual."),
    SAVER("saver", "Ahorro", "Menos actividad de red: calidad baja con datos móviles, imágenes livianas y lo opcional solo con Wi-Fi."),
    ULTRA("ultra", "Ultra ahorro", "Prioriza lo que ya está en tu celular. Las conexiones opcionales quedan apagadas y lo online solo con Wi-Fi.");

    companion object {
        fun byId(id: String): PowerMode = values().firstOrNull { it.id == id } ?: NORMAL
    }
}

/** Regla de cada función según el modo de consumo. Nunca devuelve AUTO. */
fun modeRule(mode: String, f: NetFeature): NetRule {
    val m = PowerMode.byId(mode)
    return when (m) {
        PowerMode.NORMAL -> when (f) {
            NetFeature.PREFETCH, NetFeature.UPDATES -> NetRule.WIFI
            else -> NetRule.ANY
        }
        PowerMode.PERFORMANCE -> when (f) {
            NetFeature.PREFETCH -> NetRule.NEVER
            NetFeature.UPDATES, NetFeature.DISCOVER, NetFeature.META, NetFeature.COVERS -> NetRule.WIFI
            else -> NetRule.ANY
        }
        PowerMode.SAVER -> when (f) {
            NetFeature.SEARCH, NetFeature.STREAM, NetFeature.IMAGES, NetFeature.SPOTIFY -> NetRule.ANY
            NetFeature.PREFETCH -> NetRule.NEVER
            else -> NetRule.WIFI
        }
        PowerMode.ULTRA -> when (f) {
            NetFeature.PREFETCH, NetFeature.LYRICS, NetFeature.COVERS, NetFeature.META,
            NetFeature.DISCOVER, NetFeature.ARTISTS, NetFeature.UPDATES -> NetRule.NEVER
            else -> NetRule.WIFI
        }
    }
}

fun parseRules(raw: String): Map<String, NetRule> {
    val out = LinkedHashMap<String, NetRule>()
    for (part in raw.split(';')) {
        val i = part.indexOf('=')
        if (i <= 0) continue
        val f = NetFeature.byId(part.substring(0, i).trim()) ?: continue
        val r = NetRule.byId(part.substring(i + 1).trim()) ?: continue
        if (r != NetRule.AUTO) out[f.id] = r
    }
    return out
}

fun encodeRules(m: Map<String, NetRule>): String =
    m.entries.filter { it.value != NetRule.AUTO && NetFeature.byId(it.key) != null }.joinToString(";") { it.key + "=" + it.value.id }

/** Regla efectiva: la elegida por el usuario para esa función o, si no hay, la del modo. */
fun effectiveRule(mode: String, overrides: Map<String, NetRule>, f: NetFeature): NetRule =
    overrides[f.id]?.takeIf { it != NetRule.AUTO } ?: modeRule(mode, f)

fun allowedBy(rule: NetRule, metered: Boolean): Boolean = when (rule) {
    NetRule.NEVER -> false
    NetRule.WIFI -> !metered
    else -> true
}

/** Calidad del audio en streaming: "low" (~48 kbps), "normal" (~128 kbps) o "best" (la más alta). */
fun streamQualityFor(mode: String, metered: Boolean, qualityWifi: String, qualityMobile: String): String {
    val chosen = (if (metered) qualityMobile else qualityWifi).let { if (it == "low" || it == "best") it else "normal" }
    return when (PowerMode.byId(mode)) {
        PowerMode.ULTRA -> "low"
        PowerMode.SAVER -> if (metered) "low" else if (chosen == "best") "normal" else chosen
        else -> chosen
    }
}

/** Elige el formato de audio según la calidad pedida (bitrate en bits/s). Devuelve el índice elegido o -1. */
fun pickAudioIndex(bitrates: List<Int>, quality: String): Int {
    if (bitrates.isEmpty()) return -1
    var best = 0
    for (i in bitrates.indices) {
        val better = when (quality) {
            "low" -> bitrates[i] < bitrates[best]
            "best" -> bitrates[i] > bitrates[best]
            else -> Math.abs(bitrates[i] - 128_000) < Math.abs(bitrates[best] - 128_000)
        }
        if (better) best = i
    }
    return best
}

/** ¿Pedir imágenes chicas (ahorro) en vez de las normales? */
fun smallImagesFor(mode: String, metered: Boolean): Boolean = when (PowerMode.byId(mode)) {
    PowerMode.SAVER, PowerMode.ULTRA -> true
    else -> metered
}

/** Los modos de rendimiento y ultra ahorro reducen efectos visuales. */
fun reduceVisualsFor(mode: String): Boolean = PowerMode.byId(mode).let { it == PowerMode.PERFORMANCE || it == PowerMode.ULTRA }

fun scaledMs(baseMs: Int, scalePct: Int, reduce: Boolean): Int =
    if (reduce) (baseMs * 0.4f).toInt().coerceAtLeast(0) else (baseMs.toLong() * scalePct.coerceAtLeast(0) / 100L).toInt()

/**
 * Pide la versión chica de una imagen de YouTube (las filas de una lista no necesitan 512 px).
 * Sirve para portadas de lh3.googleusercontent.com, avatares de yt3.ggpht.com y miniaturas de i.ytimg.com.
 * Si no reconoce la dirección, la devuelve igual.
 */
fun thumbSized(url: String, px: Int): String {
    if (!url.startsWith("http")) return url
    val size = px.coerceIn(48, 1200)
    if (url.contains("googleusercontent.com") || url.contains("ggpht.com")) {
        val i = url.lastIndexOf('=')
        if (i <= 0) return url
        val tail = url.substring(i + 1)
        return when {
            Regex("^w\\d+-h\\d+.*").matches(tail) -> url.substring(0, i + 1) + "w$size-h$size-l90-rj"
            Regex("^s\\d+.*").matches(tail) -> url.substring(0, i + 1) + "s$size-c-k-c0x00ffffff-no-rj"
            else -> url
        }
    }
    if (url.contains("i.ytimg.com/vi/")) {
        val m = Regex("(https://i\\.ytimg\\.com/vi/[A-Za-z0-9_-]{11}/)(default|mqdefault|hqdefault|sddefault|maxresdefault)\\.jpg").find(url) ?: return url
        val name = when {
            size <= 200 -> "mqdefault"      // 320x180, ~8 KB, sin barras negras
            size <= 400 -> "hqdefault"
            else -> m.groupValues[2]
        }
        return m.groupValues[1] + name + ".jpg" + url.substring(m.range.last + 1)
    }
    return url
}

/** Tamaños de imagen que se piden (pocos, para que la misma portada no se baje diez veces en tamaños distintos). */
fun imageBucket(px: Int, small: Boolean): Int {
    val steps = intArrayOf(160, 320, 640, 1200)
    val cap = if (small) 320 else 1200
    val want = px.coerceAtLeast(1)
    return steps.firstOrNull { it >= want }?.coerceAtMost(cap) ?: cap
}

/**
 * Datos móviles gastados según un resumen de [DataLedger.totals]: lo mayor entre la suma de los módulos medidos por la app
 * y el total que informa Android para la app (que incluye lo que usa el motor de descarga por su cuenta).
 */
fun mobileTotal(summary: Map<String, Pair<Long, Long>>): Long {
    val modules = summary.filterKeys { it != "_total" }.values.sumOf { it.first }
    return maxOf(modules, summary["_total"]?.first ?: 0L)
}

/** ¿Se pasó del tope mensual (en MB)? Un tope de 0 significa "sin aviso". */
fun overDataLimit(limitMb: Int, usedBytes: Long): Boolean = limitMb > 0 && usedBytes >= limitMb.toLong() * 1024L * 1024L

/** "20250115" para una fecha en milisegundos (hora local). */
fun dayKey(ms: Long, tz: java.util.TimeZone = java.util.TimeZone.getDefault()): String {
    val c = java.util.Calendar.getInstance(tz)
    c.timeInMillis = ms
    return "%04d%02d%02d".format(c.get(java.util.Calendar.YEAR), c.get(java.util.Calendar.MONTH) + 1, c.get(java.util.Calendar.DAY_OF_MONTH))
}

/**
 * Libro de datos: cuántos bytes bajó/subió cada módulo, por día y por tipo de red.
 * Todo en memoria; la persistencia la hace DataMeter.
 */
class DataLedger {
    private val m = HashMap<String, LongArray>()      // "día|módulo|m/w" -> [bajados, subidos]

    @Synchronized
    fun add(day: String, module: String, mobile: Boolean, rx: Long, tx: Long) {
        if (rx <= 0 && tx <= 0) return
        val a = m.getOrPut(day + "|" + module + "|" + (if (mobile) "m" else "w")) { LongArray(2) }
        a[0] += rx.coerceAtLeast(0); a[1] += tx.coerceAtLeast(0)
    }

    /** módulo -> (bytes con datos móviles, bytes con Wi-Fi) sumando los días elegidos. */
    @Synchronized
    fun totals(days: Set<String>): Map<String, Pair<Long, Long>> {
        val out = HashMap<String, LongArray>()
        for ((k, v) in m) {
            val p = k.split('|')
            if (p.size != 3 || p[0] !in days) continue
            val a = out.getOrPut(p[1]) { LongArray(2) }
            if (p[2] == "m") a[0] += v[0] + v[1] else a[1] += v[0] + v[1]
        }
        return out.mapValues { it.value[0] to it.value[1] }
    }

    @Synchronized
    fun daysPresent(): Set<String> = m.keys.map { it.substringBefore('|') }.toSet()

    @Synchronized
    fun encodeDay(day: String): String =
        m.entries.filter { it.key.startsWith("$day|") }.joinToString("\n") { it.key + "|" + it.value[0] + "|" + it.value[1] }

    @Synchronized
    fun loadDay(text: String) {
        for (line in text.split('\n')) {
            val p = line.split('|')
            if (p.size != 5) continue
            val rx = p[3].toLongOrNull() ?: continue
            val tx = p[4].toLongOrNull() ?: continue
            m[p[0] + "|" + p[1] + "|" + p[2]] = longArrayOf(rx, tx)
        }
    }

    @Synchronized
    fun dropDaysNotIn(keep: Set<String>) {
        m.keys.removeAll { it.substringBefore('|') !in keep }
    }

    @Synchronized
    fun clear() = m.clear()
}
