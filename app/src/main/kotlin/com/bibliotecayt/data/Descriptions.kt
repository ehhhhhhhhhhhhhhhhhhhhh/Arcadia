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

/** Datos de la canción que se pueden sacar con seguridad de la descripción de YouTube. */
data class DescInfo(val album: String?, val year: Int, val genre: String?, val label: String?)

private val yearLineRe = Regex("^(?:℗|released on|release date|año|fecha de lanzamiento|lanzamiento)\\b\\D{0,24}((?:19|20)\\d{2})\\b", RegexOption.IGNORE_CASE)
private val genreLineRe = Regex("^(?:genre|género|genero)\\s*[:：]\\s*([\\p{L}][\\p{L} &/\\-]{1,30})$", RegexOption.IGNORE_CASE)
private val hashtagRe = Regex("#([\\p{L}\\d]+)")
private val hashtagGenres = mapOf(
    "reggaeton" to "Reggaetón", "reguetón" to "Reggaetón", "trap" to "Trap", "rap" to "Rap", "hiphop" to "Hip-Hop",
    "rock" to "Rock", "rocknacional" to "Rock", "pop" to "Pop", "cumbia" to "Cumbia", "cumbia420" to "Cumbia",
    "rkt" to "RKT", "cuarteto" to "Cuarteto", "salsa" to "Salsa", "bachata" to "Bachata", "merengue" to "Merengue",
    "folklore" to "Folklore", "tango" to "Tango", "jazz" to "Jazz", "blues" to "Blues", "metal" to "Metal", "punk" to "Punk",
    "indie" to "Indie", "electronica" to "Electrónica", "electrónica" to "Electrónica", "edm" to "Electrónica",
    "house" to "House", "techno" to "Techno", "reggae" to "Reggae", "rnb" to "R&B", "kpop" to "K-Pop", "lofi" to "Lo-Fi"
)

/**
 * Año: «Provided to YouTube by» (℗ / Released on) o una línea explícita de año. NO se usa la fecha de subida del video.
 * Género: una línea «Género: …» o un hashtag conocido. Álbum y sello: solo de las descripciones oficiales.
 */
fun descInfo(desc: String): DescInfo {
    val lines = desc.lines().map { it.trim() }.filter { it.isNotEmpty() }
    val prov = parseProvided(desc)
    var year = prov?.year ?: 0
    if (year <= 0) year = lines.firstNotNullOfOrNull { yearLineRe.find(it)?.groupValues?.get(1)?.toIntOrNull() } ?: 0
    val genre = lines.firstNotNullOfOrNull { genreLineRe.find(it)?.groupValues?.get(1)?.trim() }
        ?: hashtagRe.findAll(desc).firstNotNullOfOrNull { hashtagGenres[it.groupValues[1].lowercase()] }
    return DescInfo(prov?.album, year, genre, prov?.label)
}
