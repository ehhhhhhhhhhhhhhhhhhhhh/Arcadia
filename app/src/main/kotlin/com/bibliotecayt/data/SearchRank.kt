package com.bibliotecayt.data

/** Un álbum encontrado en YouTube Music (para armar la búsqueda "álbum completo y en orden"). */
data class AlbumHit(val name: String, val artist: String, val browseId: String, val thumb: String = "")

private val versionWords = listOf(
    "live", "en vivo", "remix", "karaoke", "cover", "instrumental", "sped up", "slowed", "reverb", "acoustic",
    "acustico", "8d", "nightcore", "tribute", "made famous", "originally performed", "mashup", "bootleg", "rework"
)

private fun hasWord(hay: String, w: String): Boolean =
    Regex("(^|[^a-z0-9])" + Regex.escape(w) + "($|[^a-z0-9])").containsMatchIn(hay)

/** Cuántas marcas de "versión" (live, remix, karaoke...) tiene la canción y no pediste en la búsqueda. */
fun versionPenalty(song: Remote, query: String): Int {
    val hay = norm(song.title + " " + (song.album ?: ""))
    val q = norm(query)
    return versionWords.count { hasWord(hay, it) && !hasWord(q, it) }
}

/** Cuántas marcas de "versión" tiene la canción Y también las pediste en la búsqueda. */
fun versionMatches(song: Remote, query: String): Int {
    val hay = norm(song.title + " " + (song.album ?: ""))
    val q = norm(query)
    return versionWords.count { hasWord(hay, it) && hasWord(q, it) }
}

/**
 * El título sin aclaraciones que no cambian de qué canción se trata: «Money (2011 Remastered Version)», «Money - Remastered»,
 * «Money [Official Audio]», «Money (feat. X)». Se conservan las que SÍ cambian la canción (en vivo, remix, acústica…).
 */
fun cleanRankTitle(title: String): String {
    val noise = Regex("(?i)remaster|official|audio|video|lyric|visuali|feat\\.?|ft\\.?|explicit|deluxe|single version|album version|mono|stereo|hd|hq|4k")
    var t = title
    t = Regex("[(\\[][^)\\]]*[)\\]]").replace(t) { m -> if (noise.containsMatchIn(m.value) && versionWords.none { hasWord(norm(m.value), it) }) "" else m.value }
    t = Regex("(?i)\\s[-–]\\s(\\d{4}\\s)?(remaster(ed)?|single version|album version|mono|stereo)\\b.*$").replace(t, "")
    return t.trim().ifEmpty { title }
}

fun scoreSong(song: Remote, query: String): Double {
    val q = normLoose(query)
    val t = normLoose(cleanRankTitle(song.title))
    val a = normLoose(song.artist)
    val al = normLoose(song.album ?: "")
    var s = 0.0
    s += when {
        q.isNotEmpty() && t == q -> 100.0
        q.isNotEmpty() && t.startsWith(q) -> 70.0
        t.length >= 3 && q.contains(t) -> 60.0
        else -> similarity(t, q) * 50.0
    }
    s += if (a.isNotEmpty() && q.isNotEmpty() && (q.contains(a) || a.contains(q))) 25.0 else similarity(a, q) * 15.0
    if (al.isNotEmpty() && al == q) s += 40.0
    s -= versionPenalty(song, query) * 40.0
    s += versionMatches(song, query) * 30.0       // pediste "live" y esta lo es
    return s
}

/**
 * ¿La búsqueda es el nombre de un álbum? Todas las palabras del álbum deben estar en lo que escribiste y
 * todo lo que escribiste debe explicarse con el álbum + el artista ("abbey road", "the beatles abbey road").
 */
fun bestAlbumMatch(query: String, albums: List<AlbumHit>): AlbumHit? {
    val q = normLoose(query)
    if (q.length < 2) return null
    val qt = tokensOf(query).toSet()
    var best: AlbumHit? = null
    var bestScore = 0.0
    for (a in albums) {
        val nt = tokensOf(a.name).toSet()
        val at = tokensOf(a.artist).toSet()
        if (nt.isEmpty()) continue
        if (!nt.all { it in qt }) continue
        if (!qt.all { it in nt || it in at }) continue
        if (q == normLoose(a.artist) && normLoose(a.name) == q) continue   // buscaste al artista, no al álbum homónimo
        // el álbum original gana a las ediciones con aclaraciones: "Abbey Road" antes que "Abbey Road (Remastered)"
        val sc = (if (normLoose(a.name) == q) 2.0 else 1.0) + nt.size * 0.01 - a.name.length * 0.001 + (if (norm(a.name) == norm(query)) 0.5 else 0.0)
        if (sc > bestScore) { best = a; bestScore = sc }
    }
    return best
}

/**
 * Bono por la posición que YouTube Music le dio al resultado. YouTube Music ordena por relevancia y popularidad
 * (reproducciones), así que la posición es nuestra mejor señal de popularidad: el 1.º suma 12 puntos y se va apagando.
 * Es chico a propósito: desempata entre coincidencias parecidas, no pasa a una coincidencia exacta por encima de una floja.
 */
fun rankBonus(position: Int): Double = 30.0 * Math.pow(0.82, position.toDouble())

/** Bono si el artista ya forma parte de tu música (tu biblioteca o lo que escuchás): "el Money que vos escuchás". */
fun personalBonus(song: Remote, heard: Set<String>): Double = if (norm(song.artist) in heard) 4.0 else 0.0

/**
 * Lo que sabemos de tus gustos: reproducciones por artista (clave = [norm]) y por canción (clave = id de video).
 * Un artista que escuchás mucho pesa más que uno que solo está en la biblioteca; una canción que ya reproduciste, más todavía.
 */
class Affinity(val artistPlays: Map<String, Int> = emptyMap(), val songPlays: Map<String, Int> = emptyMap()) {
    fun bonus(song: Remote): Double {
        val a = artistPlays[norm(song.artist)] ?: 0
        val s = songPlays[song.id] ?: 0
        return minOf(14.0, if (a > 0) 3.0 + 2.5 * Math.log(1.0 + a) else 0.0) + minOf(8.0, if (s > 0) 4.0 + Math.log(1.0 + s) else 0.0)
    }
}

/**
 * Orden final de la búsqueda: primero el álbum completo y en orden (si buscaste un álbum), después lo
 * demás por parecido + popularidad; remixes, en vivo, karaoke y compañía quedan al final salvo que los hayas pedido.
 * [heard] = artistas (normalizados con [norm]) que ya escuchás; suma un empujón a sus canciones.
 */
fun orderResults(query: String, songs: List<Remote>, albumTracks: List<Remote>?, heard: Set<String> = emptySet(), affinity: Affinity? = null): List<Remote> {
    // Si hay una versión oficial que coincide con lo buscado, las versiones (en vivo, remix...) van después de todo lo oficial
    val hasOfficial = songs.any { versionPenalty(it, query) == 0 && scoreSong(it, query) >= 50.0 }
    // «reconocida»: un resultado sin álbum es casi siempre un video subido por cualquiera; los de álbum son las grabaciones oficiales
    fun total(i: IndexedValue<Remote>) = scoreSong(i.value, query) + rankBonus(i.index) + personalBonus(i.value, heard) +
        (affinity?.bonus(i.value) ?: 0.0) + (if (i.value.album.isNullOrBlank()) -12.0 else 0.0) +
        (if (i.value.durationSec in 1..44 || i.value.durationSec > 12 * 60) -10.0 else 0.0)
    val ranked = songs.withIndex()
        .sortedWith(
            compareBy<IndexedValue<Remote>> { if (hasOfficial && versionPenalty(it.value, query) > 0) 1 else 0 }
                .thenByDescending { total(it) }.thenBy { it.index }
        )
        .map { it.value }
    // la misma grabación subida por canales distintos se muestra una vez; las versiones reales (en vivo, remix…) se conservan
    if (albumTracks.isNullOrEmpty()) return dedupeRecordings(ranked)
    val ids = albumTracks.map { it.id }.toSet()
    return albumTracks.distinctBy { it.id } + dedupeRecordings(ranked.filter { it.id !in ids })
}

/** Álbumes que vale la pena mostrar como tarjeta compacta: el que coincide con lo buscado y hasta 2 parecidos. */
fun relevantAlbums(query: String, hits: List<AlbumHit>, best: AlbumHit?, max: Int = 3): List<AlbumHit> {
    val q = normLoose(query)
    if (q.length < 2) return emptyList()
    val qt = tokensOf(query).toSet()
    val out = ArrayList<AlbumHit>()
    best?.let { out.add(it) }
    for (h in hits) {
        if (out.size >= max) break
        if (out.any { it.browseId == h.browseId }) continue
        val nt = tokensOf(h.name).toSet()
        val at = tokensOf(h.artist).toSet()
        val nameInQuery = nt.isNotEmpty() && nt.all { it in qt }
        val queryInside = qt.isNotEmpty() && qt.all { it in nt || it in at }
        if (nameInQuery || queryInside || similarity(h.name, query) >= 0.7) out.add(h)
    }
    return out.take(max)
}

/** Artistas que vale la pena mostrar: solo los que se llaman como lo buscado (si no, "Money" traería cualquier artista suelto). */
fun relevantArtists(query: String, hits: List<ArtistHit>, max: Int = 3): List<ArtistHit> {
    val q = normLoose(query)
    if (q.length < 2) return emptyList()
    return hits.filter { h ->
        val n = normLoose(h.name)
        n.isNotEmpty() && (n == q || similarity(h.name, query) >= 0.7 || (n.length >= 4 && q.contains(n)) || (q.length >= 4 && n.startsWith(q)))
    }.take(max)
}
