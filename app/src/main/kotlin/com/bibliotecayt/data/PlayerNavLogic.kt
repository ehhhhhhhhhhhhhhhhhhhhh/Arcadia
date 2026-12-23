package com.bibliotecayt.data

/*
 * Ir al artista / álbum desde el reproductor (puro: se prueba en la JVM).
 * El artista de una canción suele venir como «A, B», «A & B» o «A feat. B»; la biblioteca guarda cada artista por separado, así
 * que antes el toque no encontraba nada y solo mostraba un aviso. Se prueba el texto completo y después el primer artista.
 */
private val SEPARATORS = listOf(", ", " & ", " feat. ", " feat ", " ft. ", " ft ", " featuring ", " x ", " · ", " / ", "; ")

/** Nombres a probar, en orden: el texto completo primero y luego el primer artista de la lista (sin repetir ni vacíos). */
fun artistCandidates(artist: String): List<String> {
    val full = artist.trim()
    if (full.isEmpty()) return emptyList()
    var firstPart = full
    var cut = Int.MAX_VALUE
    for (sep in SEPARATORS) {
        val i = full.indexOf(sep, ignoreCase = true)
        if (i in 1 until cut) cut = i
    }
    if (cut != Int.MAX_VALUE) firstPart = full.substring(0, cut).trim()
    return listOf(full, firstPart).filter { it.isNotEmpty() }.distinct()
}

/** Clave del primer candidato que existe en la biblioteca, o null. [norm] es el normalizador de claves de la app. */
fun matchArtistKey(libraryKeys: Set<String>, artist: String, norm: (String) -> String): String? =
    artistCandidates(artist).map(norm).firstOrNull { it in libraryKeys }

/** Clave de álbum («artista\u0001álbum») del primer candidato de artista que existe, o null. */
fun matchAlbumKey(libraryKeys: Set<String>, artist: String, album: String, norm: (String) -> String): String? {
    if (album.isBlank()) return null
    val a = norm(album)
    return artistCandidates(artist).map { norm(it) + "\u0001" + a }.firstOrNull { it in libraryKeys }
}
