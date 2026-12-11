package com.bibliotecayt.data

/** Una canción "de la nube" (resultado de búsqueda, mix, fila de una playlist). */
data class Remote(
    val id: String, val title: String, val artist: String, val album: String?,
    val durationSec: Long, val thumb: String
) {
    val url: String get() = "https://www.youtube.com/watch?v=$id"
}

/** kind 0 = canciones, 1 = artistas nuevos (una canción representativa por artista) */
data class Section(val title: String, val items: List<Remote>, val kind: Int = 0)
