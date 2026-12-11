package com.bibliotecayt.data

import kotlin.random.Random
import kotlin.math.sqrt

/*
 * Recomendaciones configurables (parte pura, probada en la JVM).
 *
 * Tres perillas independientes:
 *  1. Estilo  ([RecoMode]): "similar" (parecido a lo que ya tenés), "balanced" (equilibrado, como siempre) o "discover" (conocer música nueva).
 *  2. Origen  ([selectSeeds]): de qué se parte: todo, solo tus ♥, solo lo que escuchaste o solo lo reciente.
 *  3. Novedad ([passesNovelty]): sin filtro, sin canciones que ya escuchaste o tenés, o solo artistas que todavía no conocés.
 */

object RecoMode {
    const val SIMILAR = "similar"
    const val BALANCED = "balanced"
    const val DISCOVER = "discover"
    fun valid(m: String) = if (m == SIMILAR || m == DISCOVER) m else BALANCED
}

object RecoSource {
    const val ALL = "all"
    const val LIKES = "likes"
    const val HISTORY = "history"
    const val RECENT = "recent"
    fun valid(m: String) = if (m == LIKES || m == HISTORY || m == RECENT) m else ALL
}

object RecoNovelty {
    const val ANY = "any"
    const val UNSEEN = "unseen"            // sin canciones que ya escuchaste o tenés
    const val NEW_ARTISTS = "newArtists"   // solo artistas que no conocés
    fun valid(m: String) = if (m == UNSEEN || m == NEW_ARTISTS) m else ANY
}

/** Secciones que arma el motor; cada una se puede apagar. id -> nombre. */
val RECO_SECTIONS: List<Pair<String, String>> = listOf(
    "mix" to "Tu mix diario",
    "radios" to "Radio de cada artista",
    "newartists" to "Descubrí artistas nuevos",
    "more" to "Más del artista que más escuchás",
    "top" to "Tus más escuchadas / favoritas"
)

fun recoSectionOn(offCsv: String, id: String): Boolean = id !in parseAreas(offCsv)

fun toggleRecoSection(offCsv: String, id: String, enabled: Boolean): String {
    val ids = RECO_SECTIONS.map { it.first }
    val off = parseAreas(offCsv).filter { it in ids }.toMutableSet()
    if (enabled) off.remove(id) else if (id in ids) off.add(id)
    return ids.filter { it in off }.joinToString(",")
}

data class RecoSeed(val videoId: String, val title: String, val artist: String, val thumb: String?, val plays: Int, val lastAt: Long)

/**
 * Canciones de las que se parte. [history] = lo escuchado, [likes] = tus ♥ (cada ♥ vale como 3 reproducciones).
 * Sin repetidos (se suman las reproducciones) y de más a menos escuchada.
 */
fun selectSeeds(history: List<RecoSeed>, likes: List<RecoSeed>, source: String, now: Long, recentDays: Int = 30): List<RecoSeed> {
    val pool = when (RecoSource.valid(source)) {
        RecoSource.LIKES -> likes
        RecoSource.HISTORY -> history
        RecoSource.RECENT -> history.filter { it.lastAt >= now - recentDays * 86_400_000L }
        else -> history + likes
    }
    return pool.groupBy { it.videoId }
        .map { (_, l) -> l.first().copy(plays = l.sumOf { it.plays }, lastAt = l.maxOf { it.lastAt }) }
        .sortedByDescending { it.plays }
}

enum class PickStyle { WEIGHTED, TOP, UNIFORM }

/** Cómo arma sus listas cada estilo. */
data class RecoPlan(
    val pick: PickStyle,            // cómo se eligen los artistas de partida
    val artistPool: Int,            // entre cuántos de tus artistas se elige
    val knownFirst: Boolean,        // en cada lista, lo de artistas que ya conocés va primero
    val knownCap: Double?,          // fracción máxima de lo de artistas que ya conocés (null = sin tope)
    val newArtistsMax: Int          // cuántos artistas nuevos muestra la sección de descubrimiento
)

fun planFor(mode: String): RecoPlan = when (RecoMode.valid(mode)) {
    RecoMode.SIMILAR -> RecoPlan(PickStyle.TOP, 8, knownFirst = true, knownCap = null, newArtistsMax = 8)
    RecoMode.DISCOVER -> RecoPlan(PickStyle.UNIFORM, 30, knownFirst = false, knownCap = 0.25, newArtistsMax = 24)
    else -> RecoPlan(PickStyle.WEIGHTED, 15, knownFirst = false, knownCap = null, newArtistsMax = 14)
}

/** Elige hasta [k] artistas de partida: los más escuchados (TOP), al azar con más peso a los más escuchados (WEIGHTED) o parejo (UNIFORM). */
fun <T> pickArtists(pool: List<Pair<T, Int>>, k: Int, style: PickStyle, rnd: Random): List<T> {
    val items = pool.toMutableList()
    if (style == PickStyle.TOP) return items.sortedByDescending { it.second }.take(k).map { it.first }
    val out = ArrayList<T>()
    while (out.size < k && items.isNotEmpty()) {
        val w = items.map { if (style == PickStyle.UNIFORM) 1.0 else sqrt(it.second.toDouble().coerceAtLeast(1.0)) }
        var r = rnd.nextDouble() * w.sum()
        var idx = 0
        for (i in w.indices) { r -= w[i]; if (r <= 0) { idx = i; break } }
        out.add(items.removeAt(idx).first)
    }
    return out
}

/** ¿Esta canción entra según el filtro de novedad? */
fun passesNovelty(novelty: String, songKnown: Boolean, artistKnown: Boolean): Boolean = when (RecoNovelty.valid(novelty)) {
    RecoNovelty.UNSEEN -> !songKnown
    RecoNovelty.NEW_ARTISTS -> !artistKnown
    else -> true
}

/** Ordena y recorta una lista según el estilo: "similar" pone primero lo de artistas que ya conocés; "discover" pone primero lo nuevo y limita lo conocido. */
fun <T> arrangeByNovelty(items: List<T>, isKnown: (T) -> Boolean, plan: RecoPlan, limit: Int): List<T> {
    if (!plan.knownFirst && plan.knownCap == null) return items.take(limit)
    val known = items.filter(isKnown)
    val fresh = items.filterNot(isKnown)
    return when {
        plan.knownFirst -> (known + fresh).take(limit)
        else -> {
            val keep = fresh.take(limit)
            // tope de lo ya conocido, pero nunca tan poco que la lista no llegue a mostrarse (mínimo 4 canciones)
            val cap = maxOf((limit * (plan.knownCap ?: 1.0)).toInt(), 4 - keep.size)
            (keep + known.take(cap.coerceAtMost((limit - keep.size).coerceAtLeast(0)))).take(limit)
        }
    }
}

/** Cada cuánto se refrescan solas (horas; 0 = solo a mano). */
fun recoStale(refreshHours: Int, updatedAt: Long, now: Long, hasSections: Boolean): Boolean {
    if (!hasSections) return true
    if (refreshHours <= 0) return false
    return now - updatedAt > refreshHours * 3_600_000L
}
