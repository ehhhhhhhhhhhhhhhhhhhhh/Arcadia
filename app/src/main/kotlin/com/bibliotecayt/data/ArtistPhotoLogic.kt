package com.bibliotecayt.data

/*
 * Foto REAL de un artista: se toma del perfil de YouTube Music, nunca de la portada de un álbum.
 * Puro: se prueba en la JVM.
 */
data class PhotoCandidate(val name: String, val thumb: String)

/** Elige el resultado que realmente es ese artista (mismo nombre o casi). Si dudamos, ninguno: una foto ajena es peor que la inicial. */
fun pickArtistPhoto(name: String, hits: List<PhotoCandidate>): String? {
    val usable = hits.filter { it.thumb.isNotBlank() }
    val exact = usable.firstOrNull { normLoose(it.name) == normLoose(name) }
    if (exact != null) return exact.thumb
    return usable.firstOrNull { similarity(it.name, name) >= 0.9 }?.thumb
}

/** Formato de guardado: una línea por artista, "clave<TAB>url". Tolera líneas rotas. */
fun encodeArtistPhotos(m: Map<String, String>): String =
    m.entries.joinToString("\n") { it.key.replace('\t', ' ').replace('\n', ' ') + "\t" + it.value.replace('\t', ' ').replace('\n', ' ') }

fun decodeArtistPhotos(s: String): Map<String, String> {
    val out = LinkedHashMap<String, String>()
    for (line in s.split('\n')) {
        val p = line.split('\t')
        if (p.size == 2 && p[0].isNotBlank() && p[1].startsWith("http")) out[p[0]] = p[1]
    }
    return out
}

/** Letra para el círculo cuando todavía no hay foto. */
fun artistInitial(name: String): String =
    name.trim().firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString() ?: "♪"

/** Foto a mostrar: la guardada de seguidos/favoritos, si no la descargada del perfil, si no ninguna. */
fun realArtistPhoto(vararg sources: String?): String? = sources.firstOrNull { !it.isNullOrBlank() && it.startsWith("http") }
