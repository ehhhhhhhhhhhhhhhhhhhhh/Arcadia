package com.bibliotecayt.data

data class Provided(
    val track: String?,
    val artist: String?,
    val album: String?,
    val year: Int = 0,
    val label: String? = null,
    val released: String? = null          // "1975-10-31" (o solo el año) si la descripción lo trae
)

private val pLineRe = Regex("^℗\\s*(\\d{4})?\\s*(.*)$")
private val releasedRe = Regex("^Released on\\s*:\\s*(\\d{4})(?:-(\\d{2}))?(?:-(\\d{2}))?", RegexOption.IGNORE_CASE)

/**
 * Formato fijo de las productoras:
 *   Provided to YouTube by <distribuidora>
 *   <Canción> · <Artista> · <Artista 2>
 *   <Álbum>
 *   ℗ <año> <sello> ...
 *   Released on: 1975-10-31
 * De acá salen título, artista, álbum, año y sello sin tener que buscar en ningún otro lado.
 */
fun parseProvided(desc: String): Provided? {
    val lines = desc.lines().map { it.trim() }
    val idx = lines.indexOfFirst { it.startsWith("Provided to YouTube by", true) }
    if (idx < 0) return null
    val rest = lines.drop(idx + 1).filter { it.isNotEmpty() }
    val head = rest.getOrNull(0)?.split("·")?.map { it.trim() }?.filter { it.isNotEmpty() } ?: emptyList()
    val al = rest.getOrNull(1)?.takeIf { !it.startsWith("℗") && !it.startsWith("Released on", true) }
    var pYear = 0
    var label: String? = null
    var released: String? = null
    var rYear = 0
    for (l in rest) {
        val pm = pLineRe.find(l)
        if (pm != null && pYear == 0 && label == null) {
            pYear = pm.groupValues[1].toIntOrNull() ?: 0
            label = pm.groupValues[2].trim().trimEnd('.').ifBlank { null }
            continue
        }
        val rm = releasedRe.find(l)
        if (rm != null && released == null) {
            rYear = rm.groupValues[1].toIntOrNull() ?: 0
            released = buildString {
                append(rm.groupValues[1])
                if (rm.groupValues[2].isNotEmpty()) append('-').append(rm.groupValues[2])
                if (rm.groupValues[3].isNotEmpty()) append('-').append(rm.groupValues[3])
            }
        }
    }
    val year = if (rYear in 1900..2100) rYear else if (pYear in 1900..2100) pYear else 0
    return Provided(head.getOrNull(0), head.getOrNull(1), al, year, label, released)
}
