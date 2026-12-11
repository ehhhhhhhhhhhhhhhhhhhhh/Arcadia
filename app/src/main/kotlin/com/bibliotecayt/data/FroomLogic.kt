package com.bibliotecayt.data

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/*
 * Arcadia Froom: lógica pura (se prueba en la JVM, sin Android).
 *  - períodos por calendario y avisos de "tu resumen está listo",
 *  - línea de tiempo del video vertical (qué cartel y qué mezcla va en cada cuadro),
 *  - conversión de color para el codificador, y exportación del historial a CSV.
 */

enum class FroomPeriod(val id: String, val label: String) {
    WEEK("week", "Esta semana"),
    MONTH("month", "Este mes"),
    LAST_MONTH("lastmonth", "El mes pasado"),
    YEAR("year", "Este año"),
    LAST_YEAR("lastyear", "El año pasado"),
    ALL("all", "Siempre");

    companion object {
        fun of(id: String): FroomPeriod = values().firstOrNull { it.id == id } ?: ALL
    }
}

private fun cal(now: Long, tz: TimeZone): Calendar =
    Calendar.getInstance(tz).apply { firstDayOfWeek = Calendar.MONDAY; timeInMillis = now }

private fun Calendar.startOfDay(): Calendar = apply {
    set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
}

/** Rango [desde, hasta) en milisegundos del período, por calendario (la semana empieza el lunes). null = todo el historial. */
fun froomRange(p: FroomPeriod, now: Long, tz: TimeZone = TimeZone.getDefault()): Pair<Long, Long>? = when (p) {
    FroomPeriod.ALL -> null
    FroomPeriod.WEEK -> {
        val c = cal(now, tz).startOfDay()
        val sinceMonday = (c.get(Calendar.DAY_OF_WEEK) + 5) % 7        // lunes = 0 … domingo = 6
        c.add(Calendar.DAY_OF_YEAR, -sinceMonday)
        c.timeInMillis to Long.MAX_VALUE
    }
    FroomPeriod.MONTH -> cal(now, tz).startOfDay().apply { set(Calendar.DAY_OF_MONTH, 1) }.timeInMillis to Long.MAX_VALUE
    FroomPeriod.LAST_MONTH -> {
        val to = cal(now, tz).startOfDay().apply { set(Calendar.DAY_OF_MONTH, 1) }
        val from = (to.clone() as Calendar).apply { add(Calendar.MONTH, -1) }
        from.timeInMillis to to.timeInMillis
    }
    FroomPeriod.YEAR -> cal(now, tz).startOfDay().apply { set(Calendar.DAY_OF_YEAR, 1) }.timeInMillis to Long.MAX_VALUE
    FroomPeriod.LAST_YEAR -> {
        val to = cal(now, tz).startOfDay().apply { set(Calendar.DAY_OF_YEAR, 1) }
        val from = (to.clone() as Calendar).apply { add(Calendar.YEAR, -1) }
        from.timeInMillis to to.timeInMillis
    }
}

/** Elementos cuya fecha ([at], en milisegundos) cae dentro del rango (null = todos). */
fun <T> logWithin(log: List<T>, range: Pair<Long, Long>?, at: (T) -> Long): List<T> =
    if (range == null) log else log.filter { at(it) >= range.first && at(it) < range.second }

private val MONTH_NAMES = listOf("enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre")

/** Un resumen que ya se puede ver. [key] crece con el tiempo (año*100+mes; el anual es año*100+13) y sirve para no avisar dos veces. */
data class FroomOffer(val period: FroomPeriod, val key: Int, val title: String)

/**
 * Qué resumen conviene avisar hoy, o null si ya se avisó. [lastKey] es la clave del último aviso.
 * Mensual: el mes que terminó, desde el día 1 del siguiente. Anual: desde el 20 de diciembre (año en curso) y durante enero (año pasado).
 */
fun froomOffer(now: Long, tz: TimeZone, lastKey: Int): FroomOffer? {
    val c = cal(now, tz)
    val y = c.get(Calendar.YEAR); val m = c.get(Calendar.MONTH) + 1; val d = c.get(Calendar.DAY_OF_MONTH)
    val yearly = when {
        m == 12 && d >= 20 -> FroomOffer(FroomPeriod.YEAR, y * 100 + 13, "Tu resumen de $y")
        m == 1 -> FroomOffer(FroomPeriod.LAST_YEAR, (y - 1) * 100 + 13, "Tu resumen de ${y - 1}")
        else -> null
    }
    if (yearly != null && yearly.key > lastKey) return yearly
    val pm = if (m == 1) 12 else m - 1
    val py = if (m == 1) y - 1 else y
    val monthly = FroomOffer(FroomPeriod.LAST_MONTH, py * 100 + pm, "Tu resumen de ${MONTH_NAMES[pm - 1]}")
    return if (monthly.key > lastKey) monthly else null
}

// ---------------- video ----------------

const val FROOM_FPS = 15

/** Qué se ve en un cuadro: el cartel [card], y si está pasando al siguiente, [next] mezclado en [mix] (0 = solo el actual, 1 = solo el siguiente). */
data class VFrame(val card: Int, val next: Int, val mix: Float)

fun froomFrameCount(cards: Int, secPerCard: Float, fps: Int = FROOM_FPS): Int =
    max(1, (cards * secPerCard * fps).roundToInt())

/** Cuadro [i] del video: cada cartel dura [secPerCard] y los últimos [fadeSec] se funde con el siguiente (0 = corte directo). */
fun froomFrame(i: Int, cards: Int, secPerCard: Float, fadeSec: Float, fps: Int = FROOM_FPS): VFrame {
    if (cards <= 0) return VFrame(0, 0, 0f)
    val t = i.toFloat() / fps
    val card = min((t / secPerCard).toInt(), cards - 1)
    val left = secPerCard - (t - card * secPerCard)
    if (fadeSec > 0f && card < cards - 1 && left < fadeSec) return VFrame(card, card + 1, (1f - left / fadeSec).coerceIn(0f, 1f))
    return VFrame(card, card, 0f)
}

/** Medidas del video vertical 9:16 a partir del ancho (720 → 720×1280, 1080 → 1080×1920); el codificador pide medidas pares. */
fun froomVideoSize(width: Int): Pair<Int, Int> {
    val w = max(2, width) and 1.inv()
    val h = (w * 16 / 9) and 1.inv()
    return w to h
}

private fun clamp255(v: Int) = if (v < 0) 0 else if (v > 255) 255 else v

/** ARGB → Y, U, V (BT.601, rango de video) empaquetados como (Y shl 16) or (U shl 8) or V. */
fun rgbToYuv(argb: Int): Int {
    val r = (argb shr 16) and 0xFF; val g = (argb shr 8) and 0xFF; val b = argb and 0xFF
    val y = clamp255(((66 * r + 129 * g + 25 * b + 128) shr 8) + 16)
    val u = clamp255(((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128)
    val v = clamp255(((112 * r - 94 * g - 18 * b + 128) shr 8) + 128)
    return (y shl 16) or (u shl 8) or v
}

// ---------------- movimiento ----------------

/** ¿Se reduce el movimiento? Si lo pediste en Arcadia, si el sistema tiene las animaciones apagadas, o si el ahorro de batería lo pide. */
fun reduceMotion(userSetting: Boolean, animatorScale: Float, powerSaving: Boolean): Boolean =
    userSetting || animatorScale == 0f || powerSaving

/** Cuánto dura cada historia antes de pasar sola (0 = no pasa sola: se avanza tocando). */
fun storyAdvanceMs(autoplay: Boolean, reduce: Boolean): Long = if (!autoplay || reduce) 0L else 5000L

// ---------------- historial ----------------

private fun csvCell(s: String): String =
    if (s.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + s.replace("\"", "\"\"") + "\"" else s

/** Una reproducción del historial, tal como se exporta. */
data class HistoryRow(val playedAt: Long, val title: String, val artist: String, val album: String?, val durationSec: Long, val videoId: String)

/** Historial detallado como CSV (fecha, título, artista, álbum, duración en segundos, id), de lo más viejo a lo más nuevo. */
fun historyCsv(log: List<HistoryRow>, tz: TimeZone = TimeZone.getDefault()): String {
    val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).apply { timeZone = tz }
    val sb = StringBuilder("fecha,titulo,artista,album,duracion_seg,id\n")
    for (e in log.sortedBy { it.playedAt }) {
        sb.append(fmt.format(Date(e.playedAt))).append(',')
            .append(csvCell(e.title)).append(',').append(csvCell(e.artist)).append(',').append(csvCell(e.album.orEmpty())).append(',')
            .append(e.durationSec).append(',').append(csvCell(e.videoId)).append('\n')
    }
    return sb.toString()
}
