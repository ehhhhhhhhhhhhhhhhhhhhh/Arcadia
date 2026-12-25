package com.bibliotecayt.data

/*
 * Orden de los resultados de búsqueda de yt-dlp (puro). yt-dlp devuelve videos de YouTube en el orden de YouTube; aquí se prefiere
 * el audio oficial («- Topic», «Provided to YouTube») sobre covers, en vivo, remixes, karaokes o compilaciones, salvo que la
 * búsqueda los pida expresamente. El orden original desempata.
 */
data class YtCand(val id: String, val title: String, val channel: String, val durationSec: Long, val index: Int)

private val NEGATIVE = listOf("live", "en vivo", "cover", "karaoke", "reaction", "reacción", "instrumental", "remix", "sped up", "slowed",
    "nightcore", "8d", "tutorial", "lesson", "mashup", "full album", "compilation", "mix 20", "1 hour", "10 hours", "loop")

fun ytScore(query: String, c: YtCand): Double {
    val q = query.lowercase()
    val t = c.title.lowercase()
    val ch = c.channel.lowercase()
    var s = -c.index * 0.5
    if (ch.endsWith("- topic")) s += 30
    if ("provided to youtube" in t) s += 20
    if ("official audio" in t || "audio oficial" in t) s += 12
    if ("official video" in t || "video oficial" in t || "official music video" in t) s += 2
    if ("lyric" in t) s -= 2
    for (w in NEGATIVE) if (w in t && w !in q) s -= 25
    if (c.durationSec in 1..44) s -= 15
    if (c.durationSec > 15 * 60 && "mix" !in q && "album" !in q && "full" !in q) s -= 15
    return s
}

fun rankYtResults(query: String, items: List<YtCand>): List<YtCand> =
    items.sortedWith(compareByDescending<YtCand> { ytScore(query, it) }.thenBy { it.index })
