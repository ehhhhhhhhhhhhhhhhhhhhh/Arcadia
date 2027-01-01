package com.bibliotecayt.data

// Lógica pura (sin Android) de la biblioteca: índice A–Z, orden manual, filtros de álbumes, menú y campos elegibles.

// ---------------------------------------------------------------- índice A–Z
val AZ_LETTERS: List<Char> = listOf('#') + ('A'..'Z').toList()

/**
 * Letra del índice para un texto: la primera letra sin tilde ("Ñandú" → N, "Éxitos" → E, "¿Qué?" → Q).
 * Números, símbolos y alfabetos que no son latinos van a "#".
 */
fun indexLetter(s: String): Char {
    val c = norm(s).firstOrNull { it.isLetterOrDigit() } ?: return '#'
    return if (c in 'a'..'z') c.uppercaseChar() else '#'
}

/** Primera posición de cada letra. La lista tiene que venir ordenada por ese mismo texto. */
fun letterStarts(texts: List<String>): Map<Char, Int> {
    val m = LinkedHashMap<Char, Int>()
    texts.forEachIndexed { i, t -> m.putIfAbsent(indexLetter(t), i) }
    return m
}

/** A dónde saltar al tocar [letter]: su propio comienzo; si no hay, la siguiente letra que exista; si no, la última. */
fun jumpIndex(letter: Char, starts: Map<Char, Int>): Int? {
    if (starts.isEmpty()) return null
    starts[letter]?.let { return it }
    val abc = AZ_LETTERS.drop(1)
    val i = abc.indexOf(letter)
    // una letra que no existe nunca manda a los números: va a la siguiente y, si no hay, a la anterior
    if (i >= 0) {
        for (j in i + 1 until abc.size) starts[abc[j]]?.let { return it }
        for (j in i - 1 downTo 0) starts[abc[j]]?.let { return it }
    }
    return starts['#'] ?: starts.values.minOrNull()
}

/** Orden del índice del costado: con los números al final, el # va abajo. */
fun azLetters(symbols: String): List<Char> = if (symbols == "last") AZ_LETTERS.drop(1) + '#' else AZ_LETTERS

/** Letra que corresponde a un punto del riel (0 = arriba, 1 = abajo). */
fun letterAt(fraction: Float, letters: List<Char>): Char {
    if (letters.isEmpty()) return '#'
    val i = (fraction * letters.size).toInt().coerceIn(0, letters.size - 1)
    return letters[i]
}

/** Letra de la fila que está arriba de todo en pantalla (para resaltarla en el índice). */
fun letterOfIndex(texts: List<String>, firstVisible: Int): Char? = texts.getOrNull(firstVisible)?.let { indexLetter(it) }

// ---------------------------------------------------------------- orden manual (álbumes)
private const val ORDER_SEP = '\u0002'

fun encodeOrder(keys: List<String>): String = keys.joinToString(ORDER_SEP.toString())
fun decodeOrder(s: String): List<String> = if (s.isEmpty()) emptyList() else s.split(ORDER_SEP).filter { it.isNotEmpty() }

/** Aplica el orden guardado: lo que ya estaba ordenado va primero (si todavía existe); lo nuevo, al final y sin perderse. */
fun <T> applyManualOrder(items: List<T>, saved: List<String>, key: (T) -> String): List<T> {
    if (saved.isEmpty()) return items
    val pos = HashMap<String, Int>()
    saved.forEachIndexed { i, k -> pos.putIfAbsent(k, i) }
    val known = items.filter { key(it) in pos }.sortedBy { pos.getValue(key(it)) }
    val fresh = items.filter { key(it) !in pos }
    return known + fresh
}

/** Mueve un elemento de [from] a [to] (índices de la lista actual). Fuera de rango no hace nada. */
fun <T> moveItem(list: List<T>, from: Int, to: Int): List<T> {
    if (from !in list.indices || to !in list.indices || from == to) return list
    val m = list.toMutableList()
    m.add(to, m.removeAt(from))
    return m
}

// ---------------------------------------------------------------- filtro de la lista de álbumes
object AlbumFilter {
    const val LIBRARY = "library"       // como siempre: los álbumes de tu biblioteca
    const val HEARTED = "hearted"       // solo con ♥ (el álbum o alguna de sus canciones)
    const val HEARD = "heard"           // escuchaste aunque sea una canción (se muestran completos al abrirlos)
    const val FAV_FIRST = "favFirst"    // como siempre, pero los álbumes favoritos van primero
}

/** Lo que se sabe de un álbum para decidir si aparece en la lista. */
data class AlbumFacts(val inLibrary: Boolean, val favAlbum: Boolean, val heartedSongs: Int, val heardSongs: Int, val saved: Boolean = false)

fun albumVisible(mode: String, f: AlbumFacts): Boolean = when (mode) {
    AlbumFilter.HEARTED -> f.favAlbum || f.heartedSongs > 0
    AlbumFilter.HEARD -> f.favAlbum || f.heardSongs > 0 || f.saved
    else -> f.inLibrary || f.favAlbum || f.saved
}

/** ¿Va arriba de todo? Solo en el modo "favoritos primero". */
fun albumPinned(mode: String, f: AlbumFacts): Boolean = mode == AlbumFilter.FAV_FIRST && f.favAlbum

// ---------------------------------------------------------------- menú ⋮ y campos elegibles
private fun csv(s: String): List<String> = s.split(',').map { it.trim() }.filter { it.isNotEmpty() }

/**
 * Acomoda las acciones del menú: primero las que el usuario ordenó, después las demás (en su orden original, así una
 * acción nueva de una versión posterior aparece sola al final) y se sacan las ocultas.
 */
fun arrangeMenu(ids: List<String>, hiddenCsv: String, orderCsv: String): List<String> {
    val hidden = csv(hiddenCsv).toSet()
    val order = csv(orderCsv)
    val pos = HashMap<String, Int>()
    order.forEachIndexed { i, id -> pos.putIfAbsent(id, i) }
    return ids.withIndex().sortedBy { pos[it.value] ?: (order.size + it.index) }.map { it.value }.filter { it !in hidden }
}

/** Todos los datos de una canción que se pueden elegir para mostrar en los detalles (el orden de la lista es el predeterminado). */
val DETAIL_FIELD_IDS = listOf("album", "year", "genre", "trackNo", "duration", "label", "quality", "size", "path")

/** Datos que se pueden mostrar debajo del título en el reproductor. */
val PLAYER_INFO_IDS = listOf("album", "year", "genre", "trackNo")

/** Campos elegidos, en el orden guardado, quedándose solo con los que existen. */
fun parseFields(csv: String, allowed: List<String>): List<String> = csv(csv).filter { it in allowed }.distinct()

fun encodeFields(list: List<String>): String = list.joinToString(",")

fun toggleField(list: List<String>, id: String, allowed: List<String>): List<String> =
    if (id in list) list - id else parseFields(encodeFields(list + id), allowed)

fun moveField(list: List<String>, id: String, delta: Int): List<String> {
    val i = list.indexOf(id)
    return if (i < 0) list else moveItem(list, i, (i + delta).coerceIn(0, list.lastIndex))
}

// ---------------------------------------------------------------- orden por nombre
internal fun textGroup(raw: String, symbols: String): Int {
    if (raw.isBlank()) return 3
    // «¿Qué?» o «(Hola)» cuentan por su primera letra, igual que en el índice del costado
    if (raw.firstOrNull { it.isLetterOrDigit() }?.isLetter() == true) return 1
    return when (symbols) { "first" -> 0; "last" -> 2; else -> 1 }
}

internal fun nameText(raw: String): String = norm(raw).dropWhile { !it.isLetterOrDigit() }

/** Orden por nombre (álbumes y artistas) respetando dónde van los números y símbolos. */
fun nameCompare(a: String, b: String, symbols: String): Int {
    val g = textGroup(a, symbols) - textGroup(b, symbols)
    return if (g != 0) g else natCompare(nameText(a), nameText(b))
}
