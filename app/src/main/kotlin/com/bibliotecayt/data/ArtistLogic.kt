package com.bibliotecayt.data

// Lógica pura (sin Android) de artistas y radios inteligentes. Se prueba en la JVM.

// ---------------------------------------------------------------- claves de artista
/** Un artista al que se quiere ir: por nombre (de tu biblioteca) o de YouTube Music (con su id). */
data class ArtistRef(val name: String, val browseId: String?) {
    val isRemote: Boolean get() = browseId != null
}

private const val REMOTE_PREFIX = "ya:"

/** "ya:<browseId>:<nombre>" para un artista de la nube; para uno de tu biblioteca la clave es el nombre normalizado. */
fun remoteArtistKey(name: String, browseId: String): String = "$REMOTE_PREFIX$browseId:$name"

/** Interpreta una clave de artista. Los nombres pueden llevar ":" (por eso se corta solo en las dos primeras). */
fun parseArtistKey(key: String): ArtistRef {
    if (key.startsWith(REMOTE_PREFIX)) {
        val rest = key.removePrefix(REMOTE_PREFIX)
        val i = rest.indexOf(':')
        if (i > 0) {
            val id = rest.substring(0, i)
            val name = rest.substring(i + 1)
            if (id.isNotBlank() && name.isNotBlank()) return ArtistRef(name, id)
        }
    }
    return ArtistRef(key, null)
}

// ---------------------------------------------------------------- nombres de artistas en una canción
private val splitRe = Regex("\\s*(,|&|\\+|;|/|\\bfeat\\.?|\\bft\\.?|\\bfeaturing\\b|\\bcon\\b|\\bwith\\b|\\by\\b|\\band\\b|\\bx\\b)\\s*", RegexOption.IGNORE_CASE)

/**
 * Los artistas de una canción tal como los escribe YouTube: "A, B & C", "A feat. B", "A x B".
 * Se devuelven normalizados. Ojo: "Simon & Garfunkel" o "Los Ratones Paranoicos" se conservan además COMPLETOS,
 * así que un artista cuyo nombre lleva "&" o "y" también se reconoce.
 */
fun artistNames(raw: String): List<String> {
    val whole = normLoose(raw)
    if (whole.isEmpty()) return emptyList()
    val parts = raw.split(splitRe).map { normLoose(it) }.filter { it.isNotEmpty() }
    return (listOf(whole) + parts).distinct()
}

/** ¿Esta canción es de ese artista (sola o en colaboración)? */
fun isByArtist(songArtist: String, wanted: String): Boolean {
    val w = normLoose(wanted)
    if (w.isEmpty()) return false
    return w in artistNames(songArtist)
}

// ---------------------------------------------------------------- secciones de la pestaña Artistas
data class ArtistSections(val followed: List<String>, val others: List<String>)

/**
 * Qué artistas se muestran y cómo, según el modo elegido en Ajustes:
 *  - "followed": solo los que seguís;
 *  - "all": todos los identificados (biblioteca + seguidos), en una sola lista;
 *  - "both": primero los que seguís y aparte los demás.
 * Las claves son nombres normalizados.
 */
fun artistSections(mode: String, library: List<String>, followed: List<String>): ArtistSections {
    val f = followed.distinct()
    val fs = f.toSet()
    return when (mode) {
        "followed" -> ArtistSections(f, emptyList())
        "both" -> ArtistSections(f, library.distinct().filter { it !in fs })
        else -> ArtistSections(emptyList(), (library + f).distinct())
    }
}

// ---------------------------------------------------------------- discografía
/** Ordena discos por año (los de año desconocido van al final). */
fun sortReleases(list: List<ArtistRelease>, newestFirst: Boolean = true): List<ArtistRelease> {
    val dated = list.filter { it.year > 0 }
    val undated = list.filter { it.year <= 0 }.sortedBy { normLoose(it.name) }
    val sortedDated = if (newestFirst) dated.sortedWith(compareByDescending<ArtistRelease> { it.year }.thenBy { normLoose(it.name) })
    else dated.sortedWith(compareBy<ArtistRelease> { it.year }.thenBy { normLoose(it.name) })
    return sortedDated + undated
}

/** Saca repetidos: mismo id, o mismo nombre y año (YouTube a veces lista el mismo disco dos veces). */
fun dedupeReleases(list: List<ArtistRelease>): List<ArtistRelease> {
    val ids = HashSet<String>()
    val names = HashSet<String>()
    val out = ArrayList<ArtistRelease>()
    for (r in list) {
        if (r.browseId.isNotBlank() && !ids.add(r.browseId)) continue
        if (!names.add(normLoose(r.name) + "|" + r.year)) continue
        out.add(r)
    }
    return out
}

/** Junta lo ya cargado con lo que llegó después ("Ver todo"), sin repetir y conservando el orden. */
fun mergeReleases(first: List<ArtistRelease>, more: List<ArtistRelease>): List<ArtistRelease> = dedupeReleases(first + more)

/** Discos "solo del artista": los de colaboraciones que firma otro (YouTube los mezcla en "Aparece en") se separan. */
fun ownReleases(list: List<ArtistRelease>, artist: String): List<ArtistRelease> =
    list.filter { it.artist.isBlank() || isByArtist(it.artist, artist) }

// ---------------------------------------------------------------- radios
object RadioMode {
    const val ARTIST = "artist"
    const val SIMILAR = "similar"
    const val DISCOVER = "discover"
    val all = listOf(ARTIST, SIMILAR, DISCOVER)
    fun valid(s: String) = if (s in all) s else SIMILAR
}

/** Mismo tema aunque cambie el video (misma canción subida dos veces, o con "(Official Audio)" de más). */
private fun songSignature(r: Remote): String = normLoose(cleanForLookup(r.title)) + "|" + normLoose(r.artist)

private val radioJunk = listOf("karaoke", "tribute", "made famous", "originally performed", "8d audio", "nightcore", "sped up", "slowed")

private fun looksLikeJunk(r: Remote, seedTitle: String): Boolean {
    val t = norm(r.title + " " + (r.album ?: ""))
    val s = norm(seedTitle)
    return radioJunk.any { w -> t.contains(w) && !s.contains(w) }
}

/**
 * Deja una lista de candidatas lista para sonar como radio.
 *
 * Siempre: saca la canción de origen, lo descartado ("no me gusta"), los repetidos y (con [smart]) las versiones
 * dudosas (karaoke, tributos, sped up…).
 *  - ARTIST: SOLO canciones del artista (o en colaboración donde figura). Nunca de otros artistas.
 *  - SIMILAR: parecidas, pero sin que un mismo artista llene la lista (máx. [perArtist]) ni se repita seguido.
 *  - DISCOVER: artistas que todavía no tenés en tu música; máx. 2 por artista.
 */
fun shapeRadio(
    mode: String, seedId: String, seedArtist: String, seedTitle: String,
    candidates: List<Remote>, known: Set<String>, blocked: (Remote) -> Boolean,
    smart: Boolean = true, perArtist: Int = 4
): List<Remote> {
    val m = RadioMode.valid(mode)
    val ids = HashSet<String>()
    val sigs = HashSet<String>()
    val seedSig = normLoose(cleanForLookup(seedTitle)) + "|" + normLoose(seedArtist)
    sigs.add(seedSig)
    val clean = ArrayList<Remote>()
    for (r in candidates) {
        if (r.id == seedId || r.id.isBlank()) continue
        if (blocked(r)) continue
        if (smart && looksLikeJunk(r, seedTitle)) continue
        if (!ids.add(r.id)) continue
        if (!sigs.add(songSignature(r))) continue
        clean.add(r)
    }
    return when (m) {
        RadioMode.ARTIST -> clean.filter { isByArtist(it.artist, seedArtist) }
        RadioMode.DISCOVER -> {
            val seedNames = artistNames(seedArtist).toSet()
            capPerArtist(clean.filter { r ->
                val names = artistNames(r.artist)
                names.none { it in known || it in seedNames }
            }, 2)
        }
        else -> spreadArtists(capPerArtist(clean, perArtist))
    }
}

private fun mainArtist(r: Remote): String = artistNames(r.artist).firstOrNull() ?: ""

/** Como mucho [max] canciones por artista (el primer artista de cada canción), conservando el orden. */
fun capPerArtist(list: List<Remote>, max: Int): List<Remote> {
    val count = HashMap<String, Int>()
    return list.filter { r ->
        val a = mainArtist(r)
        if (a.isEmpty()) true else { val n = (count[a] ?: 0) + 1; count[a] = n; n <= max }
    }
}

/** Evita que el mismo artista suene dos veces seguidas cuando hay otra opción (mantiene el orden general lo más posible). */
fun spreadArtists(list: List<Remote>): List<Remote> {
    if (list.size < 3) return list
    val pending = ArrayList(list)
    val out = ArrayList<Remote>(list.size)
    while (pending.isNotEmpty()) {
        val last = out.lastOrNull()?.let { mainArtist(it) }
        val i = pending.indexOfFirst { last == null || mainArtist(it) != last || mainArtist(it).isEmpty() }
        out.add(pending.removeAt(if (i >= 0) i else 0))
    }
    return out
}

/**
 * Radio de un artista: primero sus canciones más populares y después el resto (mezclado con una semilla, así no
 * suena siempre igual). Solo del artista. [popular] ya viene ordenado por popularidad.
 */
fun artistRadioList(
    artist: String, popular: List<Remote>, rest: List<Remote>, blocked: (Remote) -> Boolean, seed: Long, max: Int = 200
): List<Remote> {
    val ids = HashSet<String>()
    val sigs = HashSet<String>()
    fun ok(r: Remote): Boolean = r.id.isNotBlank() && isByArtist(r.artist, artist) && !blocked(r) &&
        ids.add(r.id) && sigs.add(songSignature(r))
    val cleanPopular = popular.filter { ok(it) }
    val head = cleanPopular.take(5)
    // las populares restantes no se pierden: entran en la mezcla de la cola
    val others = cleanPopular.drop(5) + rest.filter { ok(it) }
    val rnd = java.util.Random(seed)
    return (head + others.shuffled(rnd)).take(max)
}
