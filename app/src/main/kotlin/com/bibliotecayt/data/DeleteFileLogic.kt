package com.bibliotecayt.data

/*
 * Check azul → "eliminar el archivo descargado" (parte pura, se prueba en la JVM).
 *
 * Eliminar el archivo NO es quitar la canción de la biblioteca: la canción conserva título, álbum, año, género, me gusta,
 * historial y listas, y se puede volver a descargar. Si la canción no estaba en ninguna lista (solo existía por el archivo) se
 * la guarda en una lista interna y oculta [KEPT_ID] para que siga apareciendo en la biblioteca.
 */

/** Lista interna y oculta que mantiene en la biblioteca a las canciones cuyo archivo se eliminó y que no estaban en otra lista. */
const val KEPT_ID = -100L
const val KEPT_NAME = "Guardadas sin archivo"

enum class DeleteKind {
    /** La canción ya está en alguna lista: se borra solo el archivo. */
    KEEP_SONG,
    /** Se borra el archivo y la canción pasa a la lista oculta para seguir en la biblioteca. */
    KEEP_SONG_ADD_HOLDER,
    /** Archivo del celular que la app no creó: NO se borra, solo se saca de la biblioteca. */
    EXTERNAL_REMOVE_ONLY,
    /** Sin versión en línea: al borrar el archivo ya no queda nada que mostrar. */
    LOCAL_ONLY_REMOVE_ALL
}

fun deleteKind(videoId: String, isExternalContent: Boolean, inAnyList: Boolean): DeleteKind = when {
    isExternalContent -> DeleteKind.EXTERNAL_REMOVE_ONLY
    !Security.isVideoId(videoId) -> DeleteKind.LOCAL_ONLY_REMOVE_ALL
    inAnyList -> DeleteKind.KEEP_SONG
    else -> DeleteKind.KEEP_SONG_ADD_HOLDER
}

fun deleteDialogTitle(kind: DeleteKind): String =
    if (kind == DeleteKind.EXTERNAL_REMOVE_ONLY) "¿Quitar de la biblioteca?" else "¿Querés eliminar el archivo descargado?"

fun deleteDialogBody(kind: DeleteKind, bytes: Long): String = when (kind) {
    DeleteKind.KEEP_SONG, DeleteKind.KEEP_SONG_ADD_HOLDER ->
        "La canción sigue en tu biblioteca, con sus datos, me gusta, historial y listas, y la podés volver a descargar." +
            (if (bytes > 0) " Liberás ${freedText(bytes)}." else "")
    DeleteKind.EXTERNAL_REMOVE_ONLY -> "Este archivo es tuyo (está en tu celular): no lo borro, solo lo saco de la biblioteca."
    DeleteKind.LOCAL_ONLY_REMOVE_ALL ->
        "Esta canción no tiene versión en línea: al eliminar el archivo también desaparece de la biblioteca." +
            (if (bytes > 0) " Liberás ${freedText(bytes)}." else "")
}

fun deleteConfirmLabel(kind: DeleteKind): String = if (kind == DeleteKind.EXTERNAL_REMOVE_ONLY) "Quitar" else "Eliminar"

/** "12,4 MB" / "830 KB": espacio liberado, con coma decimal. */
fun freedText(bytes: Long): String {
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    fun one(x: Double) = String.format(java.util.Locale.US, "%.1f", x).replace('.', ',')
    return when {
        mb >= 1024 -> one(mb / 1024) + " GB"
        mb >= 1 -> one(mb) + " MB"
        else -> "${kb.toLong().coerceAtLeast(1)} KB"
    }
}

/** Datos de la canción que no caben en una fila de lista: se guardan aparte para no perderlos al borrar el archivo. */
data class KeptInfo(val year: Int, val genre: String, val label: String, val trackNo: Int, val discNo: Int)

private fun clean(s: String) = s.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ')

fun encodeKept(m: Map<String, KeptInfo>): String =
    m.entries.joinToString("\n") { (v, k) -> listOf(v, k.year, clean(k.genre), clean(k.label), k.trackNo, k.discNo).joinToString("\t") }

fun decodeKept(s: String): Map<String, KeptInfo> {
    val out = LinkedHashMap<String, KeptInfo>()
    for (line in s.lines()) {
        val p = line.split('\t')
        if (p.size < 6 || p[0].isBlank()) continue
        out[p[0]] = KeptInfo(p[1].toIntOrNull() ?: 0, p[2], p[3], p[4].toIntOrNull() ?: 0, p[5].toIntOrNull() ?: 0)
    }
    return out
}
