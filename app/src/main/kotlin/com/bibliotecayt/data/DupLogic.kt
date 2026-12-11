package com.bibliotecayt.data

import kotlin.math.abs
import kotlin.math.max

/*
 * Canciones repetidas (parte pura, probada en la JVM). Solo PROPONE: nunca borra nada por su cuenta;
 * el usuario revisa cada grupo y elige qué copias quitar.
 */

data class DupItem(
    val id: Long, val videoId: String, val title: String, val artist: String, val album: String?,
    val durationSec: Long, val sizeBytes: Long, val addedAt: Long
)

data class DupGroup(val reason: String, val items: List<DupItem>, val keepId: Long) {
    val others: List<DupItem> get() = items.filter { it.id != keepId }
}

private fun bitrateOf(i: DupItem): Double = i.sizeBytes.toDouble() / max(i.durationSec, 1L)

/** La copia que conviene conservar: mayor calidad (bytes por segundo), después la que tiene álbum, después la más antigua. */
fun pickKeeper(items: List<DupItem>): DupItem =
    items.sortedWith(compareByDescending<DupItem> { (bitrateOf(it) / 2000.0).toLong() }   // diferencias chicas de tamaño no cuentan
        .thenByDescending { !it.album.isNullOrBlank() }
        .thenBy { it.addedAt }).first()

/** Mismo video bajado dos veces, o mismo título y artista con duración casi igual. Los grupos de 2 o más. */
fun findDuplicates(all: List<DupItem>): List<DupGroup> {
    val out = ArrayList<DupGroup>()
    val used = HashSet<Long>()

    all.filter { it.videoId.length == 11 }.groupBy { it.videoId }.values.filter { it.size >= 2 }.forEach { g ->
        out.add(DupGroup("Mismo video bajado más de una vez", g, pickKeeper(g).id)); used.addAll(g.map { it.id })
    }

    all.filter { it.id !in used && normLoose(it.title).isNotEmpty() }
        .groupBy { normLoose(it.title) + "|" + normLoose(primaryArtist(it.artist)) }.values.forEach { bucket ->
            if (bucket.size < 2) return@forEach
            // dentro del mismo título y artista, solo se juntan las de duración parecida (una versión en vivo no es un duplicado)
            val clusters = ArrayList<MutableList<DupItem>>()
            for (item in bucket.sortedBy { x -> x.durationSec }) {
                val cl = clusters.firstOrNull { c -> durationClose(c.first().durationSec, item.durationSec) }
                if (cl != null) cl.add(item) else clusters.add(mutableListOf(item))
            }
            clusters.filter { it.size >= 2 }.forEach { g -> out.add(DupGroup("Mismo título y artista", g, pickKeeper(g).id)) }
        }
    return out.sortedByDescending { it.items.size }
}

private fun durationClose(a: Long, b: Long): Boolean {
    if (a <= 0L || b <= 0L) return true                  // si no se sabe la duración, se confía en el título
    return abs(a - b) <= max(3L, (max(a, b) * 0.03).toLong())
}
