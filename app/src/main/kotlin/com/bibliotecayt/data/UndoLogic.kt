package com.bibliotecayt.data

/** Texto del aviso al quitar [n] canciones de la lista [list]. */
fun removedSongsMessage(n: Int, list: String?): String = when {
    n <= 0 -> ""
    n == 1 && list != null -> "Se quitó 1 canción de «$list»"
    n == 1 -> "Se quitó 1 canción"
    list != null -> "Se quitaron $n canciones de «$list»"
    else -> "Se quitaron $n canciones"
}
