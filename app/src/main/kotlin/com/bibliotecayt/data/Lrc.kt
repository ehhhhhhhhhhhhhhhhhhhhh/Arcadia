package com.bibliotecayt.data

/** Una línea de letra sincronizada: aparece a los [ms] milisegundos. */
data class LrcLine(val ms: Long, val text: String)

private val stampRe = Regex("\\[(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?]")

/** Lee letras con formato LRC ("[01:23.45] texto"), también con varias marcas de tiempo en una misma línea. */
fun parseLrc(lrc: String): List<LrcLine> {
    val out = ArrayList<LrcLine>()
    for (raw in lrc.lines()) {
        val line = raw.trim()
        if (!line.startsWith("[")) continue
        var pos = 0
        val stamps = ArrayList<Long>()
        while (true) {
            val m = stampRe.find(line, pos)
            if (m == null || m.range.first != pos) break
            val min = m.groupValues[1].toLong()
            val sec = m.groupValues[2].toLong()
            val frac = m.groupValues[3]
            val ms = when (frac.length) { 0 -> 0L; 1 -> frac.toLong() * 100; 2 -> frac.toLong() * 10; else -> frac.take(3).toLong() }
            stamps.add(min * 60_000L + sec * 1000L + ms)
            pos = m.range.last + 1
        }
        if (stamps.isEmpty()) continue
        val text = line.substring(pos).trim()
        stamps.forEach { out.add(LrcLine(it, text)) }
    }
    return out.sortedBy { it.ms }
}

/** Índice de la línea que suena ahora (-1 si todavía no empezó la primera). */
fun currentLine(lines: List<LrcLine>, posMs: Long): Int {
    var lo = 0
    var hi = lines.size - 1
    var ans = -1
    while (lo <= hi) {
        val mid = (lo + hi) ushr 1
        if (lines[mid].ms <= posMs) { ans = mid; lo = mid + 1 } else hi = mid - 1
    }
    return ans
}

fun lrcToPlain(lines: List<LrcLine>): String = lines.joinToString("\n") { it.text }

/** Un resultado de LRCLIB (ya pasado a datos simples). */
data class LyricHit(
    val title: String, val artist: String, val album: String?, val durationSec: Long,
    val plain: String?, val synced: String?, val instrumental: Boolean
)

fun lyricHitsFrom(rows: List<Map<String, Any?>>): List<LyricHit> = rows.mapNotNull { m ->
    LyricHit(
        title = m["trackName"] as? String ?: return@mapNotNull null,
        artist = m["artistName"] as? String ?: "",
        album = m["albumName"] as? String,
        durationSec = ((m["duration"] as? Number)?.toDouble() ?: 0.0).toLong(),
        plain = (m["plainLyrics"] as? String)?.takeIf { it.isNotBlank() },
        synced = (m["syncedLyrics"] as? String)?.takeIf { it.isNotBlank() },
        instrumental = m["instrumental"] as? Boolean ?: false
    )
}

/** Primer artista de "A, B & C feat. D". */
fun mainArtist(artist: String): String =
    artist.split(Regex("\\s*(,|&|;| x | feat\\.?| ft\\.?| featuring | y )\\s*", RegexOption.IGNORE_CASE)).firstOrNull()?.trim()?.ifBlank { null } ?: artist

/** Elige el resultado que de verdad es esta canción (mismo título y artista, duración parecida); prefiere los que traen letra sincronizada. */
fun pickLyricHit(title: String, artist: String, durationSec: Long, hits: List<LyricHit>): LyricHit? {
    val qt = cleanForLookup(title)
    val scored = hits.filter { it.plain != null || it.synced != null || it.instrumental }.mapNotNull { h ->
        val ts = similarity(cleanForLookup(h.title), qt)
        val ar = maxOf(similarity(h.artist, artist), similarity(h.artist, mainArtist(artist)))
        if (ts < 0.8 || ar < 0.5) return@mapNotNull null
        if (durationSec > 0 && h.durationSec > 0 && kotlin.math.abs(h.durationSec - durationSec) > 8) return@mapNotNull null
        Triple(h, ts + ar, if (durationSec > 0 && h.durationSec > 0) kotlin.math.abs(h.durationSec - durationSec) else 4L)
    }
    return scored.sortedWith(
        compareByDescending<Triple<LyricHit, Double, Long>> { it.second }
            .thenBy { it.third }
            .thenBy { if (it.first.synced != null) 0 else 1 }
    ).firstOrNull()?.first
}
