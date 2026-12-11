package com.bibliotecayt.data

import java.text.Normalizer

// Utilidades de texto sin dependencias de Android (se pueden probar en cualquier JVM).

private val accentsRe = Regex("\\p{InCombiningDiacriticalMarks}+")
private val spacesRe = Regex("\\s+")
private val parensRe = Regex("[\\(\\[][^\\)\\]]*[\\)\\]]")
private val punctRe = Regex("[^\\p{L}\\p{N} ]+")

/** Minúsculas, sin tildes y con espacios normalizados. */
fun norm(s: String): String =
    Normalizer.normalize(s, Normalizer.Form.NFD).replace(accentsRe, "").lowercase().trim().replace(spacesRe, " ")

/** Como [norm] pero también sin paréntesis, "feat." ni signos: sirve para comparar títulos y artistas. */
fun normLoose(s: String): String {
    var t = norm(s.replace(parensRe, " "))
    t = t.replace(Regex("\\b(feat|ft|featuring)\\b.*$"), " ")
    return t.replace(punctRe, " ").replace(spacesRe, " ").trim()
}

fun tokensOf(s: String): List<String> = normLoose(s).split(' ').filter { it.isNotEmpty() }

/** Parecido entre 0 y 1 (coeficiente de Dice sobre palabras). */
fun similarity(a: String, b: String): Double {
    val na = normLoose(a)
    val nb = normLoose(b)
    if (na.isEmpty() || nb.isEmpty()) return 0.0
    if (na == nb) return 1.0
    val ta = tokensOf(a).toSet()
    val tb = tokensOf(b).toSet()
    if (ta.isEmpty() || tb.isEmpty()) return 0.0
    val inter = ta.count { it in tb }
    return 2.0 * inter / (ta.size + tb.size)
}

/** Comparación "natural": "Track 2" va antes que "Track 10". */
fun natCompare(a: String, b: String): Int {
    var i = 0
    var j = 0
    while (i < a.length && j < b.length) {
        val ca = a[i]
        val cb = b[j]
        if (ca.isDigit() && cb.isDigit()) {
            var ei = i
            while (ei < a.length && a[ei].isDigit()) ei++
            var ej = j
            while (ej < b.length && b[ej].isDigit()) ej++
            val na = a.substring(i, ei).trimStart('0')
            val nb = b.substring(j, ej).trimStart('0')
            if (na.length != nb.length) return na.length - nb.length
            val c = na.compareTo(nb)
            if (c != 0) return c
            i = ei
            j = ej
        } else {
            if (ca != cb) return ca.compareTo(cb)
            i++
            j++
        }
    }
    return (a.length - i) - (b.length - j)
}

/** 3725 s -> "1 h 2 min"; 1500 s -> "25 min"; 40 s -> "40 s". */
fun fmtListDuration(sec: Long): String {
    val s = sec.coerceAtLeast(0)
    val h = s / 3600
    val m = (s % 3600) / 60
    return when {
        h > 0 -> if (m > 0) "$h h $m min" else "$h h"
        m > 0 -> "$m min"
        else -> "$s s"
    }
}

fun cleanForLookup(title: String): String {
    var t = title
    t = t.replace(Regex("\\s*[\\(\\[][^\\)\\]]*(official|lyric|video|audio|visuali[sz]er|hd|4k|remaster|live|feat|ft\\.|with)[^\\)\\]]*[\\)\\]]", RegexOption.IGNORE_CASE), "")
    t = t.replace(Regex("\\s+-\\s+(remaster(ed)?|\\d{4} remaster(ed)?|remastered \\d{4}|single version|radio edit|mono|stereo).*$", RegexOption.IGNORE_CASE), "")
    return t.replace(spacesRe, " ").trim()
}
