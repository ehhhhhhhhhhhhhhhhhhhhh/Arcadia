package com.bibliotecayt.data

/*
 * Qué canciones de la biblioteca se completan solas (álbum, año y género) y en qué orden. Puro: se prueba en la JVM.
 * Regla: si algo no se encontró, no se vuelve a intentar hasta pasadas dos semanas (no se gasta red cada vez que abrís la app).
 */
const val META_RETRY_MS = 14L * 24 * 3600_000
const val META_AUTO_BATCH = 30
/** Al reproducir: si no se encontró todo, se vuelve a intentar al día siguiente. */
const val META_PLAY_RETRY_MS = 24L * 3600_000

data class MetaRow(val id: Long, val videoId: String, val album: String?, val year: Int, val genre: String?)

fun metaNeeds(album: String?, year: Int, genre: String?): Boolean =
    album.isNullOrBlank() || year <= 0 || genre.isNullOrBlank()

/** Hasta [max] canciones a revisar: las que les falta algo y no se intentaron hace poco; primero las nunca intentadas. */
fun metaBatch(rows: List<MetaRow>, tried: Map<String, Long>, now: Long, max: Int = META_AUTO_BATCH): List<MetaRow> =
    rows.filter { it.videoId.isNotBlank() && metaNeeds(it.album, it.year, it.genre) }
        .filter { r -> tried[r.videoId]?.let { now - it >= META_RETRY_MS } ?: true }
        .sortedBy { tried[it.videoId] ?: 0L }
        .take(max)
