package com.bibliotecayt.data

import java.util.Calendar
import java.util.TimeZone

/** Una canción con su cantidad de reproducciones dentro de un período. */
data class SongAgg(
    val videoId: String, val title: String, val artist: String, val album: String?,
    val thumb: String?, val durationSec: Long, val plays: Int
)

data class TopItem(val name: String, val sub: String?, val thumb: String?, val plays: Int)

/** Todo lo que muestran los carteles para compartir. */
data class WrappedData(
    val period: Period,
    val totalSeconds: Long,
    val totalPlays: Int,
    val distinctSongs: Int,
    val distinctArtists: Int,
    val topSongs: List<TopItem>,
    val topArtists: List<TopItem>,
    val topAlbums: List<TopItem>,
    val peakHour: Int,            // 0..23, -1 si no hay datos
    val activeDays: Int,
    val topSong: SongAgg?,
    val label: String = period.label       // nombre del período que se muestra en los carteles
)

private const val DAY_MS = 24L * 3600_000L
private const val FALLBACK_SEC = 210L   // si no se conoce la duración se estima 3:30

fun aggregateLog(events: List<PlayLog>): List<SongAgg> =
    events.groupBy { it.videoId }.map { (id, l) ->
        val last = l.maxByOrNull { it.playedAt }!!
        SongAgg(id, last.title, last.artist, last.album, last.thumb?.takeIf { it.isNotBlank() }, l.maxOf { it.durationSec }, l.size)
    }

/** Para "Siempre": usa el contador acumulado de cada canción (incluye lo escuchado antes de existir el registro por fecha). */
fun aggregatePlayed(played: Collection<Played>, lib: List<LibSong>): List<SongAgg> {
    val byVid = lib.associateBy { it.videoId }
    return played.filter { it.plays > 0 }.map { p ->
        val l = byVid[p.videoId]
        SongAgg(p.videoId, l?.title ?: p.title, l?.artist ?: p.artist, l?.album, l?.thumb ?: p.thumb?.takeIf { it.isNotBlank() },
            l?.durationSec ?: 0L, p.plays)
    }
}

fun eventsIn(period: Period, log: List<PlayLog>, now: Long): List<PlayLog> =
    if (period == Period.ALL) log else log.filter { it.playedAt >= now - period.days * DAY_MS }

fun buildWrapped(period: Period, aggs: List<SongAgg>, events: List<PlayLog>, tz: TimeZone = TimeZone.getDefault(), label: String? = null): WrappedData {
    val bySong = aggs.sortedWith(compareByDescending<SongAgg> { it.plays }.thenBy { norm(it.title) })
    val total = aggs.sumOf { it.plays }
    val seconds = aggs.sumOf { (if (it.durationSec > 0) it.durationSec else FALLBACK_SEC) * it.plays }

    val topSongs = bySong.take(10).map { TopItem(it.title, it.artist, it.thumb, it.plays) }

    val artistGroups = aggs.filter { it.artist.isNotBlank() }.groupBy { norm(it.artist) }
    val topArtists = artistGroups.values.map { l ->
        val best = l.maxByOrNull { it.plays }!!
        TopItem(best.artist, null, best.thumb, l.sumOf { it.plays })
    }.sortedWith(compareByDescending<TopItem> { it.plays }.thenBy { norm(it.name) }).take(10)

    val albumGroups = aggs.filter { !it.album.isNullOrBlank() }.groupBy { norm(it.artist) + "\u0001" + norm(it.album!!) }
    val topAlbums = albumGroups.values.map { l ->
        val best = l.maxByOrNull { it.plays }!!
        TopItem(best.album!!, best.artist, best.thumb, l.sumOf { it.plays })
    }.sortedWith(compareByDescending<TopItem> { it.plays }.thenBy { norm(it.name) }).take(10)

    var peak = -1
    var days = 0
    if (events.isNotEmpty()) {
        val hours = IntArray(24)
        val seen = HashSet<Long>()
        val cal = Calendar.getInstance(tz)
        for (e in events) {
            cal.timeInMillis = e.playedAt
            hours[cal.get(Calendar.HOUR_OF_DAY)]++
            seen.add((e.playedAt + tz.getOffset(e.playedAt)) / DAY_MS)
        }
        peak = hours.indices.maxByOrNull { hours[it] } ?: -1
        days = seen.size
    }
    return WrappedData(period, seconds, total, aggs.size, artistGroups.size, topSongs, topArtists, topAlbums, peak, days, bySong.firstOrNull(), label ?: period.label)
}
