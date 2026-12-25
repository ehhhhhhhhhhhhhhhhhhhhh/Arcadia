package com.bibliotecayt.data

/** Listas "del sistema": no se pueden borrar ni renombrar. Favoritas es una playlist real (FAV_ID = -1). */
const val SYS_ALL = -2L
const val SYS_RECENT_ADDED = -3L
const val SYS_RECENT_PLAYED = -4L
const val SYS_MOST_PLAYED = -5L
const val SYS_UNPLAYED = -6L
const val SYS_DOWNLOADED = -7L

/** Las listas que se calculan solas (todas menos Favoritas, que guarda canciones de verdad). */
fun isVirtualList(id: Long): Boolean = id <= SYS_ALL
fun isSystemList(id: Long): Boolean = id == FAV_ID || isVirtualList(id)

data class SysList(val id: Long, val name: String)

val SYS_LISTS = listOf(
    SysList(SYS_ALL, "Todas las canciones"),
    SysList(SYS_DOWNLOADED, "Descargadas"),
    SysList(FAV_ID, "Favoritas"),
    SysList(SYS_RECENT_ADDED, "Agregadas recientemente"),
    SysList(SYS_RECENT_PLAYED, "Reproducidas recientemente"),
    SysList(SYS_MOST_PLAYED, "Más reproducidas"),
    SysList(SYS_UNPLAYED, "No reproducidas")
)

enum class Period(val id: String, val label: String, val days: Int) {
    WEEK("week", "Esta semana", 7),
    MONTH("month", "Este mes", 30),
    ALL("all", "Siempre", 0);

    companion object {
        fun of(id: String): Period = values().firstOrNull { it.id == id } ?: ALL
    }
}

data class Ranked(val song: LibSong, val plays: Int)

private const val DAY_MS = 24L * 3600_000L

/** Canción que se escuchó pero no está en la biblioteca (sonó en streaming): se arma con lo que guardó el historial. */
private fun fromHistory(p: Played): LibSong =
    LibSong(p.videoId, p.title, p.artist, p.album, p.thumb?.takeIf { it.isNotBlank() }, p.durationSec, null, 0L)

fun recentlyAdded(lib: List<LibSong>, limit: Int = Int.MAX_VALUE): List<LibSong> =
    lib.sortedByDescending { it.addedAt }.take(limit)

/** Lo último que escuchaste, esté o no en tu biblioteca. */
fun recentlyPlayed(lib: List<LibSong>, played: Collection<Played>, limit: Int = Int.MAX_VALUE): List<LibSong> {
    val byVid = lib.associateBy { it.videoId }
    return played.filter { it.lastAt > 0 }.sortedByDescending { it.lastAt }.take(limit)
        .map { p -> byVid[p.videoId] ?: fromHistory(p) }
}

/** Todo lo que está descargado en el teléfono (suena sin conexión). */
fun downloadedOnly(lib: List<LibSong>): List<LibSong> = lib.filter { it.downloaded }

/** Descargadas que todavía no escuchaste ni una vez. */
fun unplayed(lib: List<LibSong>, played: Map<String, Played>): List<LibSong> =
    lib.filter { it.downloaded && (played[it.videoId]?.plays ?: 0) <= 0 }.sortedByDescending { it.addedAt }

/**
 * Más reproducidas. "Siempre" usa el contador acumulado de cada canción; semana y mes cuentan las
 * reproducciones registradas en ese período (play_log).
 */
fun mostPlayed(period: Period, lib: List<LibSong>, played: Collection<Played>, log: List<PlayLog>, now: Long, limit: Int = Int.MAX_VALUE): List<Ranked> {
    val byVid = lib.associateBy { it.videoId }
    if (period == Period.ALL) {
        return played.filter { it.plays > 0 }
            .sortedWith(compareByDescending<Played> { it.plays }.thenByDescending { it.lastAt })
            .take(limit)
            .map { p -> Ranked(byVid[p.videoId] ?: fromHistory(p), p.plays) }
    }
    val since = now - period.days * DAY_MS
    val groups = log.filter { it.playedAt >= since }.groupBy { it.videoId }
    return groups.map { (vid, rows) ->
        val last = rows.maxByOrNull { it.playedAt }!!
        val song = byVid[vid] ?: LibSong(vid, last.title, last.artist, last.album, last.thumb?.takeIf { it.isNotBlank() },
            rows.maxOf { it.durationSec }, null, 0L)
        Triple(song, rows.size, last.playedAt)
    }.sortedWith(compareByDescending<Triple<LibSong, Int, Long>> { it.second }.thenByDescending { it.third })
        .take(limit).map { Ranked(it.first, it.second) }
}
