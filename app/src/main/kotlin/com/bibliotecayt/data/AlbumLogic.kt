package com.bibliotecayt.data

import kotlin.math.abs

/*
 * Lógica de álbumes (parte pura, probada en la JVM):
 *  - unir las canciones que ya tenés con la lista completa del álbum de YouTube Music, sin repetidos y en el orden real;
 *  - ordenar un álbum que solo está en tu biblioteca;
 *  - decidir qué álbumes mostrar según el filtro elegido.
 */

/** Una canción de tu biblioteca vista desde la lógica de álbumes (sin depender de la base de datos). */
data class LocalSongRef(
    val key: String,            // clave estable de la canción en la biblioteca (LibSong.videoId)
    val videoId: String,        // id de YouTube ("" si es un archivo importado sin id)
    val title: String,
    val durationSec: Long,
    val trackNo: Int,
    val discNo: Int,
    val addedAt: Long
)

/** Una fila del álbum ya unido: viene de tu biblioteca, de YouTube Music, o de las dos. */
data class MergedRow(val local: LocalSongRef?, val remote: AlbumTrackRef?, val trackNo: Int, val discNo: Int) {
    val inLibrary: Boolean get() = local != null
    val title: String get() = local?.title ?: remote?.title ?: ""
    val videoId: String? get() = local?.videoId?.takeIf { it.isNotBlank() } ?: remote?.videoId
    val durationSec: Long get() = (local?.durationSec?.takeIf { it > 0 }) ?: remote?.durationSec ?: 0L
}

class MergedAlbum(val rows: List<MergedRow>, val duplicates: List<LocalSongRef>) {
    val totalSeconds: Long get() = rows.sumOf { it.durationSec }
    val inLibraryCount: Int get() = rows.count { it.inLibrary }
    val missingCount: Int get() = rows.count { !it.inLibrary }
}

fun albumKeyOf(artist: String, album: String): String = norm(artist) + "\u0001" + norm(album)

/**
 * Orden de un álbum que solo tiene tus canciones: primero las que tienen número de pista (por disco y pista),
 * y al final las que no traen ese dato (por cuándo las agregaste y, si empatan, por título).
 */
val localOrderComparator: Comparator<LocalSongRef> = Comparator { a, b ->
    val na = a.trackNo > 0; val nb = b.trackNo > 0
    if (na != nb) return@Comparator if (na) -1 else 1
    if (na) {
        val da = a.discNo.takeIf { it > 0 } ?: 1
        val db = b.discNo.takeIf { it > 0 } ?: 1
        if (da != db) return@Comparator da.compareTo(db)
        if (a.trackNo != b.trackNo) return@Comparator a.trackNo.compareTo(b.trackNo)
    }
    if (a.addedAt != b.addedAt) return@Comparator a.addedAt.compareTo(b.addedAt)
    natCompare(norm(a.title), norm(b.title))
}

private fun durationClose(a: Long, b: Long, tol: Long) = a <= 0 || b <= 0 || abs(a - b) <= tol

/** ¿Es la misma canción? Primero por id de YouTube; si no, por título casi idéntico y duración parecida. */
fun sameTrack(l: LocalSongRef, r: AlbumTrackRef): Boolean {
    if (l.videoId.isNotBlank() && l.videoId == r.videoId) return true
    val tl = normLoose(l.title); val tr = normLoose(r.title)
    if (tl.isEmpty() || tr.isEmpty()) return false
    if (tl == tr) return durationClose(l.durationSec, r.durationSec, 10)
    if (l.durationSec > 0 && r.durationSec > 0) return similarity(l.title, r.title) >= 0.85 && abs(l.durationSec - r.durationSec) <= 3
    return false
}

/**
 * Une tu biblioteca con la lista de YouTube Music:
 *  - el orden es el del álbum real (el que manda YouTube Music);
 *  - cada canción tuya ocupa el lugar de su pista, sin repetirse;
 *  - si tenés dos copias de la misma pista, la segunda NO aparece como fila nueva (queda en [MergedAlbum.duplicates]);
 *  - lo que tenés y no figura en el álbum remoto (edición especial, etc.) va al final, en su orden.
 * Sin lista remota, devuelve solo lo tuyo en el orden de [localOrderComparator].
 */
fun mergeAlbum(local: List<LocalSongRef>, remote: List<AlbumTrackRef>): MergedAlbum {
    val ordered = local.sortedWith(localOrderComparator)
    if (remote.isEmpty()) {
        return MergedAlbum(ordered.mapIndexed { i, l -> MergedRow(l, null, l.trackNo.takeIf { it > 0 } ?: (i + 1), l.discNo) }, emptyList())
    }
    val rem = remote.distinctBy { it.videoId }.sortedBy { it.trackNo }
    val used = HashSet<String>()
    val pick = arrayOfNulls<LocalSongRef>(rem.size)
    // 1.ª pasada: mismo id de YouTube. 2.ª: mismo título.
    for (pass in 0..1) for ((i, r) in rem.withIndex()) {
        if (pick[i] != null) continue
        val l = ordered.firstOrNull { it.key !in used && (if (pass == 0) it.videoId.isNotBlank() && it.videoId == r.videoId else sameTrack(it, r)) }
        if (l != null) { pick[i] = l; used.add(l.key) }
    }
    val rows = ArrayList<MergedRow>()
    for ((i, r) in rem.withIndex()) rows.add(MergedRow(pick[i], r, r.trackNo, 0))
    val leftovers = ordered.filter { it.key !in used }
    val dups = ArrayList<LocalSongRef>()
    val extra = ArrayList<LocalSongRef>()
    for (l in leftovers) if (rem.any { sameTrack(l, it) }) dups.add(l) else extra.add(l)
    val base = (rows.maxOfOrNull { it.trackNo } ?: 0)
    extra.forEachIndexed { i, l -> rows.add(MergedRow(l, null, l.trackNo.takeIf { it > base } ?: (base + i + 1), l.discNo)) }
    return MergedAlbum(rows, dups)
}

/** Datos mínimos de un álbum para decidir si entra en la lista según el filtro. */
data class AlbumListItem(val key: String, val favorite: Boolean, val heard: Boolean)

/**
 * Filtros de la lista de álbumes de la biblioteca:
 *  library = como siempre (todos los de tu biblioteca); favorites = solo los marcados con corazón;
 *  heard = los que escuchaste aunque sea una canción; favFirst = todos, con los favoritos primero.
 */
fun <T> filterAlbumList(mode: String, items: List<T>, info: (T) -> AlbumListItem): List<T> = when (mode) {
    "favorites" -> items.filter { info(it).favorite }
    "heard" -> items.filter { info(it).heard || info(it).favorite }
    "favFirst" -> items.sortedByDescending { info(it).favorite }       // sortedBy es estable: el resto del orden se conserva
    else -> items
}

/**
 * Orden manual guardado como "clave1|clave2|…". Las claves nuevas (que no están en la lista guardada) quedan al final
 * en su orden original; las que ya no existen se ignoran. Nunca pierde ni repite elementos.
 */
fun <T> applyManualOrder(items: List<T>, savedOrder: String, key: (T) -> String): List<T> {
    if (savedOrder.isBlank()) return items
    val rank = HashMap<String, Int>()
    savedOrder.split('\u0002').forEachIndexed { i, k -> if (k.isNotEmpty()) rank.putIfAbsent(k, i) }
    val (known, unknown) = items.partition { rank.containsKey(key(it)) }
    return known.sortedBy { rank[key(it)]!! } + unknown
}

fun encodeManualOrder(keys: List<String>): String = keys.distinct().joinToString("\u0002")

/**
 * Entre los álbumes que devuelve YouTube Music, elige el que corresponde a [name] de [artist], o null si ninguno convence.
 * Exige parecido de nombre (la edición exacta gana a "(Deluxe)" y compañía) y que el artista sea el mismo o contenga al otro.
 */
fun pickAlbumHit(name: String, artist: String, hits: List<AlbumHit>): AlbumHit? {
    val n = normLoose(name)
    if (n.isEmpty()) return null
    var best: AlbumHit? = null
    var bestScore = 0.0
    for (h in hits) {
        val hn = normLoose(h.name)
        val nameScore = when {
            hn == n -> 2.0
            similarity(h.name, name) >= 0.85 -> 1.2
            hn.startsWith(n) || n.startsWith(hn) -> if (minOf(hn.length, n.length) >= 4) 1.0 else 0.0
            else -> 0.0
        }
        if (nameScore == 0.0) continue
        val ha = normLoose(h.artist)
        // se prueba con el artista tal cual y con el principal ("A, B feat. C" -> "A"): los tags suelen traer colaboraciones
        val artistOk = listOf(artist, primaryArtist(artist)).distinct().any { cand ->
            val a = normLoose(cand)
            a.isEmpty() || ha.isEmpty() || a == ha || a.contains(ha) || ha.contains(a) || similarity(cand, h.artist) >= 0.5
        }
        if (!artistOk) continue
        val sc = nameScore - h.name.length * 0.001
        if (sc > bestScore) { best = h; bestScore = sc }
    }
    return best
}


/** El artista principal de un tag con colaboraciones: "A, B", "A feat. B", "A; B" -> "A". No corta en "&" para no romper bandas como "Simon & Garfunkel". */
fun primaryArtist(artist: String): String {
    val a = artist.trim()
    val cut = Regex("""\s*(?:,|;|\sfeat\.?\s|\sft\.?\s|\sfeaturing\s)""", RegexOption.IGNORE_CASE).find(a)
    return (if (cut != null && cut.range.first > 0) a.substring(0, cut.range.first) else a).trim()
}

/** Quita lo que suele sobrar en el nombre de un álbum: "(Deluxe Edition)", "[Remastered 2011]", "- Single", "- EP". */
fun cleanAlbumName(name: String): String =
    name.replace(Regex("""\s*[(\[][^)\]]*[)\]]"""), " ")
        .replace(Regex("""\s+-\s+(single|ep|deluxe.*|remaster.*)$""", RegexOption.IGNORE_CASE), "")
        .replace(Regex("""\s+"""), " ").trim().ifEmpty { name.trim() }

/**
 * Búsquedas para encontrar un álbum, de la más precisa a la más amplia (como mucho 2: cada una es una consulta a internet).
 * 1.ª: artista principal + nombre. 2.ª: solo el nombre limpio (sirve cuando el artista del tag no coincide con el de YouTube Music).
 */
fun albumQueries(name: String, artist: String): List<String> {
    val n = name.trim()
    if (n.isEmpty()) return emptyList()
    val pa = primaryArtist(artist)
    val first = (pa + " " + n).trim()
    val second = cleanAlbumName(n)
    return listOf(first, second).distinct()
}

/** Cada cuánto se reintenta un álbum que no se encontró (no se insiste todos los días con lo que no existe). */
const val ALBUM_RETRY_MS = 7L * 24 * 3600_000

/**
 * ¿Vale la pena pedir hoy el álbum completo? No si falta el nombre, si ya está guardado, o si se buscó hace poco y no apareció.
 * [lastMissAt] = momento de la última búsqueda sin resultado (null si nunca falló).
 */
fun shouldCompleteAlbum(name: String?, hasCache: Boolean, lastMissAt: Long?, now: Long, retryAfterMs: Long = ALBUM_RETRY_MS): Boolean {
    if (name.isNullOrBlank()) return false
    if (hasCache) return false
    if (lastMissAt != null && now - lastMissAt < retryAfterMs) return false
    return true
}
