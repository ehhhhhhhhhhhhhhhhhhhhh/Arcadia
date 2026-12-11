package com.bibliotecayt.data

/*
 * Lógica pura del reproductor (sin Android, se prueba en la JVM): fondo de la pantalla y botón "anterior".
 */

/** Cómo se pinta el fondo de la pantalla del reproductor (Ajustes → Reproductor → Fondo del reproductor). */
object PlayerBg {
    const val SMOOTH = "smooth"       // color de la portada; al cambiar de canción se mezcla de a poco
    const val INSTANT = "instant"     // color de la portada; cambia de golpe (sin animación)
    const val STATIC = "static"       // siempre el mismo degradado de Arcadia, no depende de la canción
    const val OFF = "off"             // color del tema, sin nada de la portada
    val all = listOf(SMOOTH, INSTANT, STATIC, OFF)

    fun valid(m: String): String = if (m in all) m else SMOOTH

    /** ¿El fondo toma el color de la portada? (solo entonces vale la pena calcularlo de antemano) */
    fun usesCover(m: String): Boolean = valid(m).let { it == SMOOTH || it == INSTANT }

    /** ¿El fondo es oscuro/colorido (texto blanco)? Con "off" se usa el color del tema y su texto. */
    fun colored(m: String): Boolean = valid(m) != OFF

    /** Duración de la mezcla de color en ms: solo el modo suave anima; respeta la velocidad de animaciones y el modo de consumo. */
    fun transitionMs(mode: String, animScalePct: Int, reduceVisuals: Boolean): Int =
        if (valid(mode) == SMOOTH) scaledMs(700, animScalePct, reduceVisuals) else 0
}

enum class PrevAction { PREVIOUS, RESTART }

/**
 * Qué hace el botón "anterior": si ya sonaron más de [restartAfterSec] segundos reinicia la canción; si no, pasa a la
 * anterior. Con 0 siempre pasa a la anterior. Sin canción anterior siempre reinicia (nunca queda sin hacer nada).
 */
fun prevAction(positionMs: Long, restartAfterSec: Int, hasPrevious: Boolean): PrevAction {
    if (!hasPrevious) return PrevAction.RESTART
    if (restartAfterSec <= 0) return PrevAction.PREVIOUS
    return if (positionMs > restartAfterSec * 1000L) PrevAction.RESTART else PrevAction.PREVIOUS
}

/** Texto que va debajo del título en el reproductor, según los datos elegidos (álbum se muestra aparte porque es un enlace). */
fun playerInfoLine(fields: List<String>, year: Int, genre: String?, trackNo: Int): String {
    val parts = ArrayList<String>(3)
    for (f in fields) when (f) {
        "year" -> if (year > 0) parts.add(year.toString())
        "genre" -> if (!genre.isNullOrBlank()) parts.add(genre)
        "trackNo" -> if (trackNo > 0) parts.add("Pista $trackNo")
    }
    return parts.joinToString(" · ")
}

/** Cómo se marca en una lista la canción que está sonando. */
enum class RowFx { NONE, BARS, BARS_STILL, LOADING }

/**
 * Efecto de "está sonando" en la fila: barras que bailan mientras suena, barras quietas en pausa y una ruedita mientras
 * carga. Sin animaciones (o en un modo de consumo que las reduce) las barras quedan quietas: no gasta batería.
 */
fun rowFx(isCurrent: Boolean, isPlaying: Boolean, buffering: Boolean, enabled: Boolean, reduceVisuals: Boolean, animScalePct: Int): RowFx = when {
    !enabled || !isCurrent -> RowFx.NONE
    buffering -> RowFx.LOADING
    isPlaying && !reduceVisuals && animScalePct > 0 -> RowFx.BARS
    else -> RowFx.BARS_STILL
}

/** Qué hace tocar un resultado de la búsqueda: "inherit" = lo que diga el ajuste general; "list" = esa y las siguientes; "single" = solo esa. */
fun tapSingle(searchTapMode: String, tapPlaysListGlobal: Boolean): Boolean = when (searchTapMode) {
    "single" -> true
    "list" -> false
    else -> !tapPlaysListGlobal
}

/** Cantidad de resultados de búsqueda cuya URL de audio se prepara de antemano (0 si el modo de consumo / la red no lo permite). */
fun searchWarmCount(setting: Int, prefetchOn: Boolean, prefetchAllowed: Boolean, metered: Boolean, wifiOnly: Boolean): Int =
    if (!prefetchOn || !prefetchAllowed || (wifiOnly && metered)) 0 else setting.coerceIn(0, 5)
