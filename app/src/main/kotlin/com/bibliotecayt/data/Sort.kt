package com.bibliotecayt.data

import kotlin.random.Random

enum class SortKey(val id: String, val label: String) {
    TITLE("title", "Título"),
    ARTIST("artist", "Artista"),
    ALBUM("album", "Álbum"),
    ADDED("added", "Fecha en que la agregué"),
    DURATION("duration", "Duración"),
    PLAYS("plays", "Veces reproducida"),
    LAST_PLAYED("last", "Última reproducción"),
    YEAR("year", "Año"),
    SIZE("size", "Tamaño del archivo"),
    RANDOM("random", "Aleatorio");

    companion object {
        fun of(id: String): SortKey = values().firstOrNull { it.id == id } ?: TITLE
    }
}

/** symbols: dónde van los títulos que empiezan con número o símbolo: "first" | "mixed" | "last". */
data class SortSpec(val key: SortKey, val asc: Boolean, val symbols: String)

/** Texto de la dirección según el tipo de orden ("A → Z", "Más corta primero"...). */
fun SortKey.dirLabel(asc: Boolean): String = when (this) {
    SortKey.TITLE, SortKey.ARTIST, SortKey.ALBUM -> if (asc) "A → Z" else "Z → A"
    SortKey.ADDED, SortKey.LAST_PLAYED -> if (asc) "Más antiguas primero" else "Más recientes primero"
    SortKey.DURATION -> if (asc) "Más cortas primero" else "Más largas primero"
    SortKey.PLAYS -> if (asc) "Menos escuchadas primero" else "Más escuchadas primero"
    SortKey.YEAR -> if (asc) "Más viejas primero" else "Más nuevas primero"
    SortKey.SIZE -> if (asc) "Más livianas primero" else "Más pesadas primero"
    SortKey.RANDOM -> "Al azar"
}

private fun textGroup(raw: String, symbols: String): Int {
    val c = raw.trimStart().firstOrNull() ?: return 3
    if (c.isLetter()) return 1
    return when (symbols) { "first" -> 0; "last" -> 2; else -> 1 }
}

private class Keyed(val s: LibSong, val group: Int, val text: String, val num: Long, val unknown: Boolean, val title: String)

/**
 * Ordena la biblioteca. Los números/símbolos van primero, al final o mezclados según [SortSpec.symbols]
 * (con cualquier dirección). Lo que no tiene dato (sin álbum, sin año...) queda siempre al final.
 */
fun sortSongs(list: List<LibSong>, spec: SortSpec, played: Map<String, Played>, seed: Long = 0L): List<LibSong> {
    if (spec.key == SortKey.RANDOM) return list.shuffled(if (seed == 0L) Random.Default else Random(seed))
    val textual = spec.key == SortKey.TITLE || spec.key == SortKey.ARTIST || spec.key == SortKey.ALBUM
    val keyed = list.map { s ->
        val title = norm(s.title)
        if (textual) {
            val raw = when (spec.key) { SortKey.ARTIST -> s.artist; SortKey.ALBUM -> s.album ?: ""; else -> s.title }
            Keyed(s, textGroup(raw, spec.symbols), norm(raw), 0L, false, title)
        } else {
            val p = played[s.videoId]
            val (v, unk) = when (spec.key) {
                SortKey.ADDED -> s.addedAt to (s.addedAt <= 0L)
                SortKey.DURATION -> s.durationSec to (s.durationSec <= 0L)
                SortKey.PLAYS -> (p?.plays ?: 0).toLong() to false
                SortKey.LAST_PLAYED -> (p?.lastAt ?: 0L) to ((p?.lastAt ?: 0L) <= 0L)
                SortKey.YEAR -> s.year.toLong() to (s.year <= 0)
                SortKey.SIZE -> (s.track?.sizeBytes ?: 0L) to (s.track == null || s.track.sizeBytes <= 0L)
                else -> 0L to false
            }
            Keyed(s, 0, "", v, unk, title)
        }
    }
    val dir = if (spec.asc) 1 else -1
    val cmp = Comparator<Keyed> { a, b ->
        if (textual) {
            if (a.group != b.group) return@Comparator a.group - b.group
            if (a.group == 3) return@Comparator natCompare(a.title, b.title)
            val c = natCompare(a.text, b.text) * dir
            if (c != 0) return@Comparator c
            natCompare(a.title, b.title)
        } else {
            if (a.unknown != b.unknown) return@Comparator if (a.unknown) 1 else -1
            val c = a.num.compareTo(b.num) * dir
            if (c != 0) return@Comparator c
            natCompare(a.title, b.title)
        }
    }
    return keyed.sortedWith(cmp).map { it.s }
}
