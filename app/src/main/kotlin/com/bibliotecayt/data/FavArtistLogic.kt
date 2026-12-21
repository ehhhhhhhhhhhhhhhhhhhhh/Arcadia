package com.bibliotecayt.data

/*
 * Artistas FAVORITOS (el corazón del perfil), independientes de «Seguir». Puro: se prueba en la JVM.
 * Se guardan aparte de Room (un archivo de preferencias chico) para no tocar el esquema de la base de datos.
 *  - Seguir: aparece en la biblioteca.
 *  - Favorito: aparece en la biblioteca y además pesa más en las recomendaciones.
 */

data class FavArtist(val ref: String, val name: String, val browseId: String?, val thumb: String?, val at: Long)

private fun clean(s: String?) = (s ?: "").replace('\t', ' ').replace('\n', ' ').replace('\r', ' ')

fun encodeFavArtists(m: Collection<FavArtist>): String =
    m.joinToString("\n") { listOf(it.ref, it.name, it.browseId, it.thumb, it.at.toString()).joinToString("\t") { x -> clean(x?.toString()) } }

fun decodeFavArtists(s: String): Map<String, FavArtist> {
    val out = LinkedHashMap<String, FavArtist>()
    for (line in s.lineSequence()) {
        val p = line.split('\t')
        if (p.size < 5 || p[0].isBlank() || p[1].isBlank()) continue
        out[p[0]] = FavArtist(p[0], p[1], p[2].ifBlank { null }, p[3].ifBlank { null }, p[4].toLongOrNull() ?: 0L)
    }
    return out
}

/** Marca o desmarca. Devuelve el mapa nuevo (el original no se modifica). */
fun toggleFavArtist(cur: Map<String, FavArtist>, a: FavArtist): Map<String, FavArtist> =
    LinkedHashMap(cur).also { if (it.containsKey(a.ref)) it.remove(a.ref) else it[a.ref] = a }

/** Claves de artistas que aparecen en la biblioteca: los de tus canciones, los que seguís y los favoritos (sin repetir). */
fun libraryArtistRefs(local: Collection<String>, followed: Collection<String>, fav: Collection<String>): Set<String> =
    LinkedHashSet<String>().apply { addAll(local); addAll(followed); addAll(fav) }

/** Peso extra en las recomendaciones: moderado, para que no se repitan siempre los mismos artistas. */
fun artistBoost(ref: String, followed: Set<String>, fav: Set<String>): Int = when {
    ref in fav -> 12
    ref in followed -> 5
    else -> 0
}
