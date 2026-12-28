package com.bibliotecayt.data

// Lógica pura de las letras (sin Android): qué líneas se muestran, cómo se buscan y cómo se guarda una edición.

/** Una línea para mostrar. [ms] = null cuando la letra NO está sincronizada (no se finge sincronización). */
data class LyricRow(val ms: Long?, val text: String)

/**
 * Líneas a mostrar. Si hay letra sincronizada (y está permitido usarla) cada línea trae su momento; si no, se muestra el
 * texto tal cual, con las líneas en blanco entre estrofas.
 */
fun lyricRows(plain: String, synced: String?, useSynced: Boolean): List<LyricRow> {
    if (useSynced && synced != null) {
        val lines = parseLrc(synced)
        if (lines.isNotEmpty()) return lines.map { LyricRow(it.ms, it.text) }
    }
    return plain.trim('\n', '\r').lines().map { LyricRow(null, it.trimEnd()) }
}

fun lyricsAreSynced(rows: List<LyricRow>): Boolean = rows.isNotEmpty() && rows.all { it.ms != null }

/** Índice de la línea que suena ahora, o -1 si no está sincronizada / todavía no empezó. */
fun currentLyricIndex(rows: List<LyricRow>, posMs: Long): Int {
    if (!lyricsAreSynced(rows)) return -1
    var lo = 0
    var hi = rows.size - 1
    var ans = -1
    while (lo <= hi) {
        val mid = (lo + hi) ushr 1
        if ((rows[mid].ms ?: Long.MAX_VALUE) <= posMs) { ans = mid; lo = mid + 1 } else hi = mid - 1
    }
    return ans
}

/** Líneas que contienen todas las palabras buscadas (sin importar mayúsculas, tildes ni signos). Vacío si no hay búsqueda. */
fun searchLyricRows(rows: List<LyricRow>, query: String): List<Int> {
    val words = tokensOf(query)
    if (words.isEmpty()) return emptyList()
    val out = ArrayList<Int>()
    rows.forEachIndexed { i, r ->
        val t = normLoose(r.text)
        if (t.isNotEmpty() && words.all { it in t }) out.add(i)
    }
    return out
}

/** Siguiente coincidencia en círculo. [step] = +1 o -1. */
fun stepMatch(current: Int, count: Int, step: Int): Int =
    if (count <= 0) -1 else if (current < 0) (if (step >= 0) 0 else count - 1) else ((current + step) % count + count) % count

private val stampAnywhere = Regex("\\[\\d{1,3}:\\d{2}(?:[.:]\\d{1,3})?]")

/** Lo que se le muestra a quien edita: la letra con tiempos si existe (así no se pierde la sincronización), si no el texto. */
fun editableLyrics(plain: String, synced: String?): String =
    synced?.takeIf { parseLrc(it).isNotEmpty() } ?: plain

data class EditedLyrics(val plain: String, val synced: String?)

/**
 * Resultado de una edición. Si el texto trae marcas de tiempo "[mm:ss.xx]" sigue sincronizada y el texto plano sale de ahí;
 * si no las trae, queda como letra sin sincronizar.
 */
fun applyLyricsEdit(text: String): EditedLyrics {
    val t = text.trim()
    val lines = if (stampAnywhere.containsMatchIn(t)) parseLrc(t) else emptyList()
    return if (lines.isNotEmpty()) EditedLyrics(lrcToPlain(lines), t) else EditedLyrics(t, null)
}

/** Tiempo mínimo entre dos búsquedas automáticas de la MISMA canción (si no se encontró, no se insiste). */
const val LYRICS_RETRY_MS = 6L * 60 * 60 * 1000

/** ¿Buscar la letra sola? Solo si está activado, no la tenemos, la red lo permite y no se intentó hace poco. */
fun shouldAutoFetch(enabled: Boolean, hasLyrics: Boolean, netAllowed: Boolean, lastTryMs: Long?, now: Long): Boolean {
    if (!enabled || hasLyrics || !netAllowed) return false
    return lastTryMs == null || now < lastTryMs || now - lastTryMs >= LYRICS_RETRY_MS
}

/** Lo que muestra el widget «Letra»: la línea que suena, la que sigue y su índice (-1 si no hay letra sincronizada). */
data class WidgetLyric(val current: String, val next: String, val index: Int)

/** Una línea vacía (pausa instrumental) se muestra como «♪». Sin letra sincronizada no se inventa nada: índice -1 y textos vacíos. */
fun widgetLyric(rows: List<LyricRow>, posMs: Long): WidgetLyric {
    if (!lyricsAreSynced(rows)) return WidgetLyric("", "", -1)
    fun shown(i: Int) = rows.getOrNull(i)?.text?.trim()?.ifEmpty { "♪" } ?: ""
    val i = currentLyricIndex(rows, posMs)
    return if (i < 0) WidgetLyric("♪", shown(0), -2) else WidgetLyric(shown(i), shown(i + 1), i)
}
