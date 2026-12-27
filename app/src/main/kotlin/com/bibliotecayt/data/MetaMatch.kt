package com.bibliotecayt.data

import kotlin.math.abs

/** Datos de una canción encontrados en un catálogo en línea. */
data class MetaCandidate(
    val title: String,
    val artist: String,
    val album: String?,
    val year: Int,
    val genre: String?,
    val trackNo: Int,
    val durationSec: Long,
    val single: Boolean = false          // salió como sencillo ("… - Single"): se prefiere el álbum
)

private val compilationWords = listOf(
    "greatest hits", "best of", "essential", "collection", "karaoke", "tribute", "anthology", "ultimate",
    "the very best", "playlist", "now that", "hits", "gold", "mix", "lo mejor", "grandes exitos"
)

private fun isCompilation(album: String?, wantLive: Boolean): Boolean {
    val a = norm(album ?: return false)
    if (!wantLive && Regex("(^|[^a-z])live( |$)").containsMatchIn(a)) return true
    return compilationWords.any { Regex("(^|[^a-z])" + Regex.escape(it) + "($|[^a-z])").containsMatchIn(a) }
}

private fun cleanAlbum(s: String?): String? =
    s?.replace(Regex("\\s+-\\s+Single$", RegexOption.IGNORE_CASE), "")?.trim()?.takeIf { it.isNotBlank() }

/** Pasa los resultados de la API de iTunes (ya convertidos a mapas) a candidatos. */
fun itunesCandidates(results: List<Map<String, Any?>>): List<MetaCandidate> = results.mapNotNull { m ->
    val kind = m["wrapperType"] as? String
    if (kind != null && kind != "track") return@mapNotNull null
    val title = m["trackName"] as? String ?: return@mapNotNull null
    val artist = m["artistName"] as? String ?: return@mapNotNull null
    MetaCandidate(
        title = title, artist = artist, album = cleanAlbum(m["collectionName"] as? String),
        year = (m["releaseDate"] as? String)?.take(4)?.toIntOrNull() ?: 0,
        genre = (m["primaryGenreName"] as? String)?.takeIf { it.isNotBlank() },
        trackNo = (m["trackNumber"] as? Number)?.toInt() ?: 0,
        durationSec = ((m["trackTimeMillis"] as? Number)?.toLong() ?: 0L) / 1000,
        single = (m["collectionName"] as? String)?.trim()?.endsWith("- Single", ignoreCase = true) == true
    )
}

/** «hip hop» -> «Hip Hop». */
fun prettyGenre(raw: String?): String? {
    val t = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    return t.split(' ').filter { it.isNotEmpty() }.joinToString(" ") { w -> w.split('-').joinToString("-") { it.replaceFirstChar { c -> c.uppercase() } } }
}

/** Resultados de MusicBrainz (ya aplanados: title, artist, album, date, genre, lengthMs) a candidatos. Año = primera fecha de salida. */
fun musicBrainzCandidates(rows: List<Map<String, Any?>>): List<MetaCandidate> = rows.mapNotNull { m ->
    val title = (m["title"] as? String)?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
    val artist = (m["artist"] as? String)?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
    MetaCandidate(
        title = title, artist = artist, album = (m["album"] as? String)?.takeIf { it.isNotBlank() },
        year = (m["date"] as? String)?.take(4)?.toIntOrNull()?.takeIf { it in 1900..2100 } ?: 0,
        genre = prettyGenre(m["genre"] as? String), trackNo = 0,
        durationSec = ((m["lengthMs"] as? Number)?.toLong() ?: 0L) / 1000
    )
}

fun remoteCandidates(list: List<Remote>): List<MetaCandidate> =
    list.map { MetaCandidate(it.title, it.artist, it.album?.takeIf { a -> a.isNotBlank() }, 0, null, 0, it.durationSec) }

fun artistSim(a: String, b: String): Double {
    val ta = tokensOf(a).toSet()
    val tb = tokensOf(b).toSet()
    if (ta.isEmpty() || tb.isEmpty()) return 0.0
    val inter = ta.count { it in tb }
    val contain = inter.toDouble() / minOf(ta.size, tb.size)      // "Queen" dentro de "Queen & David Bowie"
    return maxOf(similarity(a, b), contain)
}

private class Scored(val c: MetaCandidate, val ts: Double, val ars: Double)

/**
 * Elige el resultado que de verdad es esta canción: mismo título, mismo artista y duración parecida.
 * Entre varias ediciones prefiere el álbum original (no recopilatorios ni en vivo) y la fecha más antigua.
 */
fun pickBest(title: String, artist: String, durationSec: Long, cands: List<MetaCandidate>): MetaCandidate? {
    val wantLive = norm(title).contains("live") || norm(title).contains("en vivo")
    val qt = cleanForLookup(title)
    val scored = cands.mapNotNull { c ->
        val ts = similarity(cleanForLookup(c.title), qt)
        val ars = artistSim(c.artist, artist)
        if (ts < 0.8 || ars < 0.5) return@mapNotNull null
        if (durationSec > 0 && c.durationSec > 0 && abs(c.durationSec - durationSec) > 12) return@mapNotNull null
        Scored(c, ts, ars)
    }
    if (scored.isEmpty()) return null
    return scored.sortedWith(
        compareBy<Scored>(
            { if (isCompilation(it.c.album, wantLive)) 1 else 0 },
            { -((it.ts + it.ars) * 10).toInt() },
            { if (it.c.album.isNullOrBlank()) 1 else 0 },
            { if (it.c.single) 1 else 0 },
            { it.c.year.takeIf { y -> y > 0 } ?: 9999 }
        )
    ).first().c
}
