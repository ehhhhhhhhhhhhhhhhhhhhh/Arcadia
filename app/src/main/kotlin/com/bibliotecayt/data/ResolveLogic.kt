package com.bibliotecayt.data

/*
 * Resolución del enlace de audio (pura: se prueba en la JVM).
 *
 * Antes las vías se probaban EN SERIE (VR hasta 11 s → embebido hasta 11 s → yt-dlp hasta 25 s): una vía caída sumaba segundos a
 * CADA canción y una URL que devolvía 403 solo se descubría cuando el reproductor ya había fallado. Ahora:
 *  - las vías corren en carrera escalonada (la 2.ª arranca a los 1,5 s si la 1.ª aún no respondió; yt-dlp a los 4 s);
 *  - una vía que falló varias veces seguidas se pasa al final un rato (interruptor), para no pagarla en cada canción;
 *  - la URL se comprueba con una petición mínima antes de entregarla (si da 403/404 se descarta y gana otra vía).
 */
enum class Strategy(val label: String) {
    VR("InnerTube (VR)"), EMBED("InnerTube (embebido)"), YTDLP("yt-dlp"),
    YTDLP_ALT("yt-dlp (cliente alternativo)"), YTDLP_COMPAT("yt-dlp (formato compatible)");
    val isYtDlp: Boolean get() = this == YTDLP || this == YTDLP_ALT || this == YTDLP_COMPAT
}

/**
 * Motor de búsqueda y extracción de audio (Ajustes → Audio en la nube y caché).
 *  - YTDLP:      solo yt-dlp (predeterminado en instalaciones nuevas). Si una estrategia falla se prueba otra DE yt-dlp; nunca InnerTube.
 *  - INNERTUBE:  InnerTube primero; yt-dlp solo como respaldo cuando InnerTube no consiguió un audio válido.
 *  - RACE:       InnerTube y yt-dlp a la vez; gana el primer resultado realmente válido y el otro se cancela (gasta más datos y CPU).
 */
enum class EngineMode(val id: String, val label: String) {
    YTDLP("ytdlp", "Only YouTube-DLP (recomendado)"),
    INNERTUBE("innertube", "InnerTube primero (yt-dlp de respaldo)"),
    RACE("race", "Carrera simultánea (más datos y CPU)");
    companion object { fun of(id: String?): EngineMode = values().firstOrNull { it.id == id } ?: YTDLP }
}

data class PlanStep(val strategy: Strategy, val delayMs: Long)

/** Estado de salud de una vía. El tiempo se pasa de afuera para poder probarlo. */
class StrategyHealth {
    private val fails = HashMap<Strategy, Int>()          // fallos seguidos
    private val lastFailAt = HashMap<Strategy, Long>()
    private val okStreak = HashMap<Strategy, Int>()

    // El resolvedor puede llamar estos métodos desde varios workers en paralelo.
    // Todas las operaciones que leen o modifican los mapas comparten el mismo monitor.
    @Synchronized
    fun ok(s: Strategy) { fails[s] = 0; okStreak[s] = (okStreak[s] ?: 0) + 1 }

    @Synchronized
    fun fail(s: Strategy, now: Long) { fails[s] = (fails[s] ?: 0) + 1; lastFailAt[s] = now; okStreak[s] = 0 }

    @Synchronized
    fun consecutiveFails(s: Strategy) = fails[s] ?: 0

    @Synchronized
    fun okStreak(s: Strategy) = okStreak[s] ?: 0

    /**
     * Cuánto se deja descansar una vía según sus fallos seguidos: 3 min, 6, 12, 24… hasta [MAX_COOLDOWN_MS]. Una vía que YouTube
     * cerró (0 aciertos y decenas de fallos) deja de gastar una consulta por canción, pero se vuelve a probar cada pocas horas.
     */
    @Synchronized
    fun cooldownMs(s: Strategy): Long {
        val f = fails[s] ?: 0
        if (f < TRIP_AFTER) return 0L
        val shift = (f - TRIP_AFTER).coerceAtMost(7)
        return minOf(TRIP_COOLDOWN_MS shl shift, MAX_COOLDOWN_MS)
    }

    /** Interruptor abierto: ≥ [TRIP_AFTER] fallos seguidos y el último hace menos que el enfriamiento. */
    @Synchronized
    fun tripped(s: Strategy, now: Long): Boolean =
        (fails[s] ?: 0) >= TRIP_AFTER && now - (lastFailAt[s] ?: 0L) < cooldownMs(s)

    /** Para guardar entre sesiones (Android cierra el proceso a menudo: sin esto cada arranque volvería a pagar los fallos). */
    @Synchronized
    fun export(): String = Strategy.values().joinToString(";") { "${it.name},${fails[it] ?: 0},${lastFailAt[it] ?: 0L}" }

    @Synchronized
    fun restore(text: String, now: Long) {
        for (part in text.split(';')) {
            val p = part.split(',')
            if (p.size != 3) continue
            val s = Strategy.values().firstOrNull { it.name == p[0] } ?: continue
            val f = p[1].toIntOrNull() ?: continue
            val at = p[2].toLongOrNull() ?: continue
            if (f < 0 || at > now + 60_000) continue
            fails[s] = f; lastFailAt[s] = at
        }
    }

    companion object { const val TRIP_AFTER = 2; const val TRIP_COOLDOWN_MS = 3 * 60_000L; const val MAX_COOLDOWN_MS = 6 * 3_600_000L }
}

object ResolvePlan {
    const val SECOND_AFTER_MS = 1_500L
    const val YTDLP_AFTER_MS = 4_000L
    const val LAST_RESORT_MS = 3_600_000L       // «solo si todo lo anterior falló»: nunca lo dispara el reloj
    const val DEADLINE_MS = 38_000L      // yt-dlp en frío puede tardar 15-25 s: mejor esperar que fallar

    /**
     * Orden y retardos de las vías. Las que están "caídas" (interruptor abierto) van al final y con más retardo: siguen
     * existiendo como último recurso y para detectar que se recuperaron, pero ya no frenan cada canción.
     * [ytdlpAllowed] = false para la precarga: yt-dlp es lento y pesado y no se lanza a ciegas.
     */
    fun plan(h: StrategyHealth, now: Long, ytdlpAllowed: Boolean, avoid: Set<Strategy> = emptySet()): List<PlanStep> {
        val all = if (ytdlpAllowed) listOf(Strategy.VR, Strategy.EMBED, Strategy.YTDLP) else listOf(Strategy.VR, Strategy.EMBED)
        // «avoid» = la vía que acaba de dar una URL que NO sirvió para esta canción: se intenta después, no primero otra vez.
        val skip = avoid.filter { it in all }.toSet()
        val healthy = all.filter { !h.tripped(it, now) && it !in skip }
        val avoided = all.filter { !h.tripped(it, now) && it in skip }
        val down = all.filter { h.tripped(it, now) }
        // Las vías «caídas» NO se lanzan solas (no gastan una consulta por canción): quedan al final con un retardo enorme y solo
        // se usan si todo lo anterior falló. Si no queda ninguna sana, se usan igual (nunca se deja la canción sin intentos).
        val ordered = healthy + avoided + down
        val out = ArrayList<PlanStep>()
        var delay = 0L
        for ((i, s) in ordered.withIndex()) {
            val d = when {
                s in down && (healthy.isNotEmpty() || avoided.isNotEmpty()) -> LAST_RESORT_MS
                i == 0 -> 0L
                s in avoided -> maxOf(delay, YTDLP_AFTER_MS)
                s == Strategy.YTDLP -> maxOf(delay + 1, YTDLP_AFTER_MS)
                else -> maxOf(delay + 1, SECOND_AFTER_MS)
            }
            out.add(PlanStep(s, d)); if (d != LAST_RESORT_MS) delay = d
        }
        // si TODO está caído, la primera sale ya y las demás escalonadas
        if (healthy.isEmpty() && avoided.isEmpty() && out.size > 1) {
            var dd = 0L
            for (k in out.indices) { dd = if (k == 0) 0L else maxOf(dd + 1, if (out[k].strategy == Strategy.YTDLP) YTDLP_AFTER_MS else SECOND_AFTER_MS); out[k] = PlanStep(out[k].strategy, dd) }
        }
        return out
    }

    /** ¿Vale la pena comprobar la URL antes de entregarla? Con 5 aciertos seguidos de esa vía deja de hacerse (ahorra ~0,2 s). */
    fun shouldProbe(h: StrategyHealth, s: Strategy): Boolean = s.isYtDlp || h.okStreak(s) < 5

    // ---------------- 6.4: planes por motor ----------------
    /** Escalera de yt-dlp: cada peldaño cambia algo real (cliente de YouTube o formato), no repite lo mismo. */
    val YT_LADDER = listOf(Strategy.YTDLP, Strategy.YTDLP_ALT, Strategy.YTDLP_COMPAT)

    /** Cuánto se espera en total por motor antes de rendirse (yt-dlp en frío con QuickJS puede tardar 15-25 s por intento). */
    fun deadlineMs(mode: EngineMode): Long = when (mode) {
        EngineMode.YTDLP -> 150_000L
        EngineMode.INNERTUBE -> 100_000L
        EngineMode.RACE -> 120_000L
    }

    /** Tope de cada ejecución de yt-dlp según el peldaño. */
    fun ytdlpTimeoutS(s: Strategy): Long = if (s == Strategy.YTDLP) 35L else 30L

    /**
     * Tope REAL de cada ejecución de yt-dlp, según lo que tarda ESTE teléfono. Con un tope fijo de 35 s (el valor de antes) un teléfono
     * lento o con poca memoria cortaba el proceso casi terminado (el arranque en frío solo puede pasar de 30 s), y cada reintento
     * volvía a empezar de cero y a fallar. Sin éxitos recientes (primer uso, arranque en frío) se da mucho margen; con ellos, el triple
     * de la mediana de las últimas extracciones (entre un mínimo y 150 s). Un proceso que de verdad se colgó se corta igual, solo que más tarde.
     */
    fun adaptiveYtTimeoutS(s: Strategy, recentOkMs: List<Long>): Long {
        val first = s == Strategy.YTDLP
        if (recentOkMs.isEmpty()) return if (first) 120L else 90L
        val sorted = recentOkMs.sorted()
        val medianS = sorted[sorted.size / 2] / 1000L
        return (medianS * 3L).coerceIn(if (first) 75L else 60L, 150L)
    }

    private fun ytSteps(h: StrategyHealth, now: Long, avoid: Set<Strategy>, firstDelay: Long): List<PlanStep> {
        val healthy = YT_LADDER.filter { !h.tripped(it, now) && it !in avoid }
        val avoided = YT_LADDER.filter { !h.tripped(it, now) && it in avoid }
        val down = YT_LADDER.filter { h.tripped(it, now) }
        // los peldaños se recorren EN ORDEN (cada uno arranca cuando falla el anterior); los «caídos» van al final
        return (healthy + avoided + down).mapIndexed { i, s -> PlanStep(s, if (i == 0) firstDelay else LAST_RESORT_MS) }
    }

    /**
     * Plan según el motor elegido. [ytdlpAllowed] = false para la precarga rápida (nunca lanza yt-dlp a ciegas).
     * Los pasos con retardo [LAST_RESORT_MS] arrancan solo cuando todo lo anterior ya falló (no los dispara el reloj).
     */
    fun planFor(mode: EngineMode, h: StrategyHealth, now: Long, ytdlpAllowed: Boolean, avoid: Set<Strategy> = emptySet()): List<PlanStep> {
        val inner = plan(h, now, false, avoid)                       // VR y embebido (las dos son InnerTube)
        val yt = ytSteps(h, now, avoid, 0L)
        return when (mode) {
            EngineMode.YTDLP -> if (ytdlpAllowed) yt else emptyList()
            EngineMode.INNERTUBE -> if (ytdlpAllowed) inner + yt.map { PlanStep(it.strategy, LAST_RESORT_MS) } else inner
            EngineMode.RACE -> if (!ytdlpAllowed) inner else (inner + yt).sortedBy { it.delayMs }   // estable: a igual retardo va primero InnerTube
        }
    }
}

/**
 * ¿Qué hacer con el resultado de la comprobación de la URL? Solo una respuesta HTTP clara de error la descarta; un tiempo de
 * espera agotado NO es prueba de que la URL esté mal (red lenta): se entrega igual y decide el reproductor.
 */
enum class ProbeVerdict { GOOD, BAD, INCONCLUSIVE }
fun probeVerdict(code: Int?, contentType: String?, timedOut: Boolean): ProbeVerdict = when {
    code == null -> if (timedOut) ProbeVerdict.INCONCLUSIVE else ProbeVerdict.BAD
    urlLooksAlive(code, contentType) -> ProbeVerdict.GOOD
    code == 429 || code >= 500 -> ProbeVerdict.INCONCLUSIVE      // el servidor está ocupado: no significa que la URL esté vencida
    else -> ProbeVerdict.BAD
}

/** Resultado de la petición mínima (Range 0-1) a la URL de audio. */
fun urlLooksAlive(code: Int, contentType: String?): Boolean {
    if (code != 200 && code != 206) return false
    return isAudioContentType(contentType)
}

/** ¿La respuesta trae audio (o video con audio)? Sin dato se acepta. Una lista HLS/DASH o una página de error, no. */
fun isAudioContentType(contentType: String?): Boolean {
    val ct = contentType?.lowercase()?.trim() ?: return true
    if ("mpegurl" in ct) return false                                   // «audio/mpegurl» también es una lista, no audio
    return ct.isEmpty() || ct.startsWith("audio/") || ct.startsWith("video/") || ct.startsWith("application/octet-stream")
}

/** false si la dirección es una lista de reproducción (HLS/DASH) y no el archivo de audio. */
fun isDirectAudioUrl(url: String): Boolean {
    val u = url.lowercase()
    val path = u.substringBefore('?')
    return !("/manifest/" in path || "hls_playlist" in path || "hls_variant" in path || path.endsWith(".m3u8") || path.endsWith(".mpd"))
}

/** ¿Lo guardado al principio de una canción es en realidad una lista o una página, no audio? */
fun looksLikeNonMedia(head: ByteArray): Boolean {
    val t = String(head, 0, minOf(head.size, 64), Charsets.ISO_8859_1).trimStart('\uFEFF', ' ', '\r', '\n', '\t').lowercase()
    return t.startsWith("#extm3u") || t.startsWith("<?xml") || t.startsWith("<mpd") || t.startsWith("<!doctype") || t.startsWith("<html")
}

/** Caché de URL guardada en disco: sobrevive si Android cierra el proceso y la reproducción se reanuda enseguida. */
object UrlCacheStore {
    const val MAX_ENTRIES = 60
    const val MAX_AGE_MS = 20 * 60_000L      // las URL van atadas a la IP: pasado un rato, mejor pedir otra
    const val MARGIN_MS = 10 * 60_000L       // no se reutiliza una URL que vence en menos de esto

    data class Entry(val key: String, val url: String, val expiresAt: Long, val savedAt: Long)

    fun encode(entries: Collection<Entry>): String =
        entries.sortedByDescending { it.savedAt }.take(MAX_ENTRIES)
            .joinToString("\n") { "${it.key}\t${it.expiresAt}\t${it.savedAt}\t${it.url}" }

    fun decode(text: String, now: Long): List<Entry> = text.lineSequence().mapNotNull { line ->
        val p = line.split('\t', limit = 4)
        if (p.size != 4) return@mapNotNull null
        val exp = p[1].toLongOrNull() ?: return@mapNotNull null
        val saved = p[2].toLongOrNull() ?: return@mapNotNull null
        val url = p[3]
        if (!url.startsWith("https://") || p[0].isBlank()) return@mapNotNull null
        if (exp <= now + MARGIN_MS || now - saved > MAX_AGE_MS || saved > now + 60_000) return@mapNotNull null
        Entry(p[0], url, exp, saved)
    }.toList()
}

/** Estadísticas por vía, para el diagnóstico (en memoria; no genera consumo). */
object ResolveStats {
    private class S { var ok = 0; var fail = 0; var lastMs = 0L; var sumMs = 0L; var lastError = "" }
    private val m = HashMap<Strategy, S>()

    @Synchronized fun record(s: Strategy, ok: Boolean, ms: Long, error: String? = null) {
        val x = m.getOrPut(s) { S() }
        if (ok) { x.ok++; x.sumMs += ms; x.lastMs = ms } else { x.fail++; x.lastError = (error ?: "").take(90) }
    }

    @Synchronized fun report(): String {
        if (m.isEmpty()) return "(todavía no se resolvió ninguna canción en esta sesión)"
        return Strategy.values().filter { it in m }.joinToString("\n") { s ->
            val x = m[s]!!
            val avg = if (x.ok > 0) x.sumMs / x.ok else 0
            "${s.label}: ${x.ok} bien, ${x.fail} fallos, última ${x.lastMs} ms, media $avg ms" + (if (x.lastError.isNotEmpty()) " · último error: ${x.lastError}" else "")
        }
    }

    @Synchronized fun reset() = m.clear()
}

/**
 * Opciones de yt-dlp para obtener solo la URL de audio.
 * IMPORTANTE: NO se fuerza ningún cliente (`player_client`). yt-dlp elige los suyos y los actualiza cuando YouTube cambia; antes se
 * forzaba android_vr (que yt-dlp sacó de sus clientes por defecto en agosto de 2026): fallaba y luego se corría TODO otra vez, así
 * que cada canción pagaba dos ejecuciones completas (~18 s de media).
 * La caché de yt-dlp (el código del reproductor de YouTube) va a una carpeta propia y persistente: sin ella se vuelve a bajar.
 */
/**
 * Solo archivos de audio que se bajan derecho por http. YouTube a veces ofrece únicamente listas de reproducción (HLS/DASH): el
 * reproductor no puede abrirlas y antes quedaban guardadas en la caché como si fueran la canción («formato incompatible» en bucle).
 */
private const val DIRECT = "[protocol^=http][protocol!*=dash]"

fun ytdlpOptions(quality: String, cacheDir: String): List<Pair<String, String?>> = listOf(
    "--no-playlist" to null,
    "--no-warnings" to null,
    "--socket-timeout" to "10",
    "--extractor-retries" to "1",
    "--cache-dir" to cacheDir,
    "-f" to when (quality) {
        "low" -> "worstaudio[ext=m4a]$DIRECT/worstaudio$DIRECT/worst[acodec!=none]$DIRECT"
        "normal" -> "bestaudio[abr<=130][ext=m4a]$DIRECT/bestaudio[abr<=130]$DIRECT/bestaudio[ext=m4a]$DIRECT/bestaudio$DIRECT/best[acodec!=none]$DIRECT"
        else -> "bestaudio[ext=m4a]$DIRECT/bestaudio$DIRECT/best[acodec!=none]$DIRECT"
    },
)

/**
 * Opciones de yt-dlp según el peldaño de la escalera:
 *  - YTDLP:        las de siempre (yt-dlp elige sus clientes; el motor de JavaScript lo aporta la biblioteca).
 *  - YTDLP_ALT:    otro cliente de YouTube que no depende del desafío de JavaScript (los nombres que el yt-dlp instalado no conozca se ignoran).
 *  - YTDLP_COMPAT: otro formato: prefiere el contenedor contrario y acepta cualquier audio (incluido un video con audio).
 */
/**
 * Opciones por peldaño. El CLIENTE de YouTube ya no es fijo por peldaño: lo decide la salud de cada cliente (ver [rungClients]) y cada
 * peldaño usa el mejor que todavía no falló; el peldaño COMPAT además cambia el formato. «default» = los clientes que trae yt-dlp.
 */
fun ytdlpOptionsFor(s: Strategy, quality: String, cacheDir: String, client: String? = null): List<Pair<String, String?>> {
    val base = ytdlpOptions(quality, cacheDir)
    val withFormat = if (s == Strategy.YTDLP_COMPAT) base.filter { it.first != "-f" } + ("-f" to "bestaudio[ext=webm]$DIRECT/bestaudio[ext=m4a]$DIRECT/bestaudio$DIRECT/best[acodec!=none]$DIRECT") else base
    return if (client != null && client != "default" && validClient(client)) withFormat + ("--extractor-args" to clientArg(client)) else withFormat
}

/** «Sign in to confirm you're not a bot»: YouTube sospecha de la conexión (no es una falla de la app ni un video concreto). */
fun looksLikeBotWall(message: String?): Boolean {
    val m = message?.lowercase() ?: return false
    return "not a bot" in m || "confirm you’re not" in m || "confirm you're not" in m
}

/** ¿El mensaje de yt-dlp apunta a una restricción de YouTube (inicio de sesión, bot, edad, región)? */
fun looksLikeAuthWall(message: String?): Boolean {
    val m = message?.lowercase() ?: return false
    return listOf("sign in", "login_required", "not a bot", "confirm your age", "age-restricted", "private video", "members-only",
        "not available in your country", "this video is not available").any { it in m }
}

/** Salida de `--print "%(id)s|%(urls)s"` para varias canciones: una línea «id|https://…» por canción que se pudo resolver. */
fun parseBatchOutput(text: String): Map<String, String> {
    val out = LinkedHashMap<String, String>()
    for (raw in text.lineSequence()) {
        val line = raw.trim()
        val bar = line.indexOf('|')
        if (bar != 11) continue
        val id = line.substring(0, 11)
        val url = line.substring(12)
        if (!Regex("[A-Za-z0-9_-]{11}").matches(id) || !url.startsWith("https://") || url.contains(' ')) continue
        out.putIfAbsent(id, url)
    }
    return out
}

/** Vencimiento real de la URL (parámetro expire, en segundos); si no viene, [fallbackMs] desde [now], con 5 min de margen. */
fun urlExpiryMs(url: String, now: Long, fallbackMs: Long = 4 * 3_600_000L): Long {
    val m = Regex("[?&]expire=(\\d{9,11})").find(url)
    val exp = m?.groupValues?.get(1)?.toLongOrNull()?.times(1000)
    return if (exp != null && exp > now) exp - 5 * 60_000L else now + fallbackMs
}

/** Las próximas canciones de la cola que conviene resolver por adelantado: solo de streaming (yt:), sin repetir ni las ya listas. */
fun aheadIds(mediaIds: List<String>, currentIndex: Int, count: Int, isReady: (String) -> Boolean): List<String> {
    val out = ArrayList<String>()
    var i = currentIndex + 1
    while (i < mediaIds.size && out.size < count) {
        val m = mediaIds[i++]
        if (!m.startsWith("yt:")) continue
        val id = m.removePrefix("yt:")
        if (id.length == 11 && id !in out && !isReady(id)) out.add(id)
    }
    return out
}

/** Texto para el usuario cuando no se puede leer un link: sin la parrafada técnica de yt-dlp (que se corta y no se entiende). */
fun friendlyLinkError(raw: String?): String {
    val m = raw?.trim().orEmpty()
    return when {
        looksLikeBotWall(m) ->
            "YouTube pidió verificar que no sos un robot para este video. No hace falta iniciar sesión: probá de nuevo en un rato, con otra red (Wi‑Fi o datos) o desde Ajustes → Mantenimiento → Medir y optimizar yt-dlp."
        looksLikeAuthWall(m) -> "Este video tiene restricciones (privado, con edad mínima o no disponible en tu región)."
        m.isBlank() -> "No se pudo leer el link."
        else -> m.lineSequence().firstOrNull { it.isNotBlank() }?.removePrefix("ERROR:")?.trim()?.take(220) ?: "No se pudo leer el link."
    }
}
