package com.bibliotecayt.data

/*
 * Tipo de versión de un resultado y duplicados de la misma grabación (parte pura).
 * La misma grabación subida por canales distintos (artista, "Topic", un sello, una letra) se muestra una sola vez; las
 * versiones de verdad distintas (en vivo, remix, acústica, otra duración…) se conservan siempre.
 */

enum class SongVersion { OFFICIAL, TOPIC, LYRIC, LIVE, REMIX, ACOUSTIC, COVER, REMASTER, INSTRUMENTAL, OTHER }

private fun has(hay: String, w: String) = Regex("(^|[^a-z0-9])" + Regex.escape(w) + "($|[^a-z0-9])").containsMatchIn(hay)

/** Clasifica por título y canal. "Topic" = audio generado por YouTube para el artista (suele ser el audio oficial del álbum). */
fun classifyVersion(title: String, artist: String): SongVersion {
    val t = norm(title)
    val a = norm(artist)
    return when {
        has(t, "live") || has(t, "en vivo") || has(t, "concierto") || has(t, "unplugged") -> SongVersion.LIVE
        has(t, "remix") || has(t, "mashup") || has(t, "bootleg") || has(t, "rework") || has(t, "nightcore") || has(t, "sped up") || has(t, "slowed") -> SongVersion.REMIX
        has(t, "acoustic") || has(t, "acustico") -> SongVersion.ACOUSTIC
        has(t, "cover") || has(t, "karaoke") || has(t, "tribute") || has(t, "made famous") || has(t, "originally performed") -> SongVersion.COVER
        has(t, "instrumental") -> SongVersion.INSTRUMENTAL
        has(t, "remastered") || has(t, "remaster") || has(t, "remasterizado") -> SongVersion.REMASTER
        has(t, "lyrics") || has(t, "lyric") || has(t, "letra") || has(t, "lyric video") -> SongVersion.LYRIC
        a.endsWith(" topic") || a.endsWith("- topic") -> SongVersion.TOPIC
        else -> SongVersion.OFFICIAL
    }
}

private val noise = Regex("""\b(official|oficial|video|audio|music|lyrics?|letra|hd|4k|hq|visualizer|videoclip|clip|remastered|remaster|topic)\b""")

/** Clave de "la misma grabación": título sin adornos + artista. */
fun recordingKey(title: String, artist: String): String {
    val t = normLoose(title).replace(noise, " ").replace(Regex("\\s+"), " ").trim()
    val a = normLoose(artist).replace(Regex("""\s*-?\s*topic$"""), "").trim()
    return "$t\u0001$a"
}

/**
 * Saca las repeticiones de una misma grabación (mismo título y artista, misma clase de versión y duración parecida).
 * Se queda con el PRIMERO (el mejor posicionado). Las versiones distintas nunca se esconden. Una duración 0 = desconocida.
 */
fun dedupeRecordings(list: List<Remote>, toleranceSec: Long = 4): List<Remote> {
    val kept = ArrayList<Remote>()
    val seenIds = HashSet<String>()
    for (r in list) {
        if (!seenIds.add(r.id)) continue
        val key = recordingKey(r.title, r.artist)
        val ver = versionGroup(classifyVersion(r.title, r.artist))
        val dup = kept.any { k ->
            recordingKey(k.title, k.artist) == key && versionGroup(classifyVersion(k.title, k.artist)) == ver &&
                (k.durationSec <= 0 || r.durationSec <= 0 || kotlin.math.abs(k.durationSec - r.durationSec) <= toleranceSec)
        }
        if (!dup) kept.add(r)
    }
    return kept
}

/** Official, Topic, Lyric y Remaster son la misma grabación en distintos envoltorios; el resto son versiones propias. */
private fun versionGroup(v: SongVersion): SongVersion = when (v) {
    SongVersion.TOPIC, SongVersion.LYRIC, SongVersion.REMASTER -> SongVersion.OFFICIAL
    else -> v
}

/** Etiqueta corta para mostrar al lado del resultado (null = versión normal, no hace falta decir nada). */
fun versionLabel(v: SongVersion): String? = when (v) {
    SongVersion.LIVE -> "En vivo"
    SongVersion.REMIX -> "Remix"
    SongVersion.ACOUSTIC -> "Acústica"
    SongVersion.COVER -> "Cover / karaoke"
    SongVersion.INSTRUMENTAL -> "Instrumental"
    SongVersion.LYRIC -> "Con letra"
    SongVersion.REMASTER -> "Remasterizada"
    else -> null
}
