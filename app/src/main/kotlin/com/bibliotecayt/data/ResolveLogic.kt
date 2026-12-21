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
enum class Strategy(val label: String) { VR("InnerTube (VR)"), EMBED("InnerTube (embebido)"), YTDLP("yt-dlp") }

data class PlanStep(val strategy: Strategy, val delayMs: Long)

/** Estado de salud de una vía. El tiempo se pasa de afuera para poder probarlo. */
class StrategyHealth {
    private val fails = HashMap<Strategy, Int>()          // fallos seguidos
    private val lastFailAt = HashMap<Strategy, Long>()
    private val okStreak = HashMap<Strategy, Int>()

    fun ok(s: Strategy) { fails[s] = 0; okStreak[s] = (okStreak[s] ?: 0) + 1 }
    fun fail(s: Strategy, now: Long) { fails[s] = (fails[s] ?: 0) + 1; lastFailAt[s] = now; okStreak[s] = 0 }
    fun consecutiveFails(s: Strategy) = fails[s] ?: 0
    fun okStreak(s: Strategy) = okStreak[s] ?: 0

    /** Interruptor abierto: ≥ [TRIP_AFTER] fallos seguidos y el último hace menos de [TRIP_COOLDOWN_MS]. */
    fun tripped(s: Strategy, now: Long): Boolean =
        (fails[s] ?: 0) >= TRIP_AFTER && now - (lastFailAt[s] ?: 0L) < TRIP_COOLDOWN_MS

    companion object { const val TRIP_AFTER = 2; const val TRIP_COOLDOWN_MS = 3 * 60_000L }
}

object ResolvePlan {
    const val SECOND_AFTER_MS = 1_500L
    const val YTDLP_AFTER_MS = 4_000L
    const val DEADLINE_MS = 38_000L      // yt-dlp en frío puede tardar 15-25 s: mejor esperar que fallar

    /**
     * Orden y retardos de las vías. Las que están "caídas" (interruptor abierto) van al final y con más retardo: siguen
     * existiendo como último recurso y para detectar que se recuperaron, pero ya no frenan cada canción.
     * [ytdlpAllowed] = false para la precarga: yt-dlp es lento y pesado y no se lanza a ciegas.
     */
    fun plan(h: StrategyHealth, now: Long, ytdlpAllowed: Boolean, avoid: Set<Strategy> = emptySet()): List<PlanStep> {
        val all = if (ytdlpAllowed) listOf(Strategy.VR, Strategy.EMBED, Strategy.YTDLP) else listOf(Strategy.VR, Strategy.EMBED)
        // «avoid» = la vía que acaba de dar una URL que NO sirvió para esta canción: se intenta al final, no primero otra vez.
        // Si solo quedara esa vía, se usa igual (no se deja la canción sin intentos).
        val skip = avoid.filter { it in all }.toSet()
        val healthy = all.filter { !h.tripped(it, now) && it !in skip }
        val down = all.filter { h.tripped(it, now) || it in skip }
        val ordered = healthy + down
        val out = ArrayList<PlanStep>()
        var delay = 0L
        for ((i, s) in ordered.withIndex()) {
            val isDown = s in down
            val d = when {
                i == 0 -> 0L
                isDown -> maxOf(delay, YTDLP_AFTER_MS)
                s == Strategy.YTDLP -> maxOf(delay + 1, YTDLP_AFTER_MS)
                else -> maxOf(delay + 1, SECOND_AFTER_MS)
            }
            out.add(PlanStep(s, d)); delay = d
        }
        return out
    }

    /** ¿Vale la pena comprobar la URL antes de entregarla? Con 5 aciertos seguidos de esa vía deja de hacerse (ahorra ~0,2 s). */
    fun shouldProbe(h: StrategyHealth, s: Strategy): Boolean = s != Strategy.YTDLP && h.okStreak(s) < 5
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
    val ct = contentType?.lowercase() ?: return true
    return ct.startsWith("audio/") || ct.startsWith("video/") || ct.startsWith("application/octet-stream")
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
