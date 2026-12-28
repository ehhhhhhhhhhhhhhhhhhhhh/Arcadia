package com.bibliotecayt.data

/**
 * Al sacar el modo aleatorio: las que siguen quedan en el orden ORIGINAL empezando por la que viene después de la que suena
 * (si sonaba la 4.ª de A B C D E F, siguen E, F y luego A, B, C). Lo que no esté en el orden original va al final, sin cambiar su lugar relativo.
 */
fun orderAfterShuffleOff(remaining: List<String>, original: List<String>, currentId: String?): List<String> {
    if (remaining.size < 2) return remaining
    val rank = HashMap<String, Int>(original.size * 2)
    original.forEachIndexed { i, id -> rank.putIfAbsent(id, i) }
    val cur = currentId?.let { rank[it] } ?: -1
    val n = original.size
    return remaining.withIndex().sortedBy { (i, id) ->
        val r = rank[id]
        val key = if (r == null) n.toLong() * 2 + i else if (r > cur) (r - cur).toLong() else (r - cur + n).toLong() + 0
        key
    }.map { it.value }
}
