package com.bibliotecayt.data

/*
 * Gestos de deslizar y respuesta háptica (parte pura, probada en la JVM).
 */

// ---------------------------------------------------------------- deslizar una canción
object SwipeAct {
    const val NONE = "none"
    /** id -> nombre. El orden es el de la lista de Ajustes. */
    val ALL: List<Pair<String, String>> = listOf(
        NONE to "Nada",
        "next" to "Reproducir a continuación",
        "queue" to "Agregar a la cola",
        "playlist" to "Agregar a una lista…",
        "like" to "Me gusta (♥ Favoritas)",
        "download" to "Descargar",
        "removeFromList" to "Quitar de esta lista",
        "radio" to "Iniciar radio",
        "select" to "Seleccionar",
        "share" to "Compartir enlace",
        "dislike" to "No me gusta (recomendar menos)"
    )
    fun valid(id: String): String = if (ALL.any { it.first == id }) id else NONE
    fun label(id: String): String = ALL.firstOrNull { it.first == id }?.second ?: "Nada"
}

/** Lo que se sabe de la fila donde se desliza: define qué acciones tienen sentido ahí. */
data class SwipeCtx(val inList: Boolean, val canSelect: Boolean, val downloaded: Boolean, val hasVideoId: Boolean)

/** La acción que realmente se ofrece en una fila: si la elegida no se puede acá, devuelve "none" (ese lado no se desliza). */
fun swipeActionFor(configured: String, c: SwipeCtx): String {
    val id = SwipeAct.valid(configured)
    return when (id) {
        "removeFromList" -> if (c.inList) id else SwipeAct.NONE
        "select" -> if (c.canSelect) id else SwipeAct.NONE
        "download" -> if (!c.downloaded && c.hasVideoId) id else SwipeAct.NONE
        "radio", "share" -> if (c.hasVideoId) id else SwipeAct.NONE
        else -> id
    }
}

// ---------------------------------------------------------------- respuesta háptica
object HapticAreas {
    /** id, nombre, descripción */
    val ALL: List<Triple<String, String, String>> = listOf(
        Triple("select", "Seleccionar canciones", "Al mantener apretado para seleccionar y al marcar o desmarcar"),
        Triple("reorder", "Reordenar", "Al empezar a arrastrar una canción para cambiarla de lugar"),
        Triple("swipe", "Gestos de deslizar", "Cuando un deslizamiento hace su acción"),
        Triple("menu", "Menús de canciones", "Al mantener apretado para abrir el menú"),
        Triple("like", "Corazón (me gusta)", "Al marcar o quitar un ♥"),
        Triple("player", "Botones del reproductor", "Reproducir/pausa, siguiente y anterior"),
        Triple("nav", "Cambiar de pestaña", "Al pasar de una pestaña a otra"),
        Triple("confirm", "Confirmaciones y avisos", "Al confirmar o deshacer un borrado y cuando una canción no se puede reproducir")
    )
    /** Lo que está apagado de fábrica (lo más "ruidoso" queda para quien lo quiera). */
    const val DEFAULT_OFF = "like,player,nav"
    val ids: List<String> get() = ALL.map { it.first }
}

fun parseAreas(csv: String): Set<String> = csv.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()

fun hapticAllowed(master: Boolean, offCsv: String, area: String): Boolean = master && area !in parseAreas(offCsv)

/** Prende o apaga una sección; devuelve el nuevo texto guardado (solo ids conocidos, sin repetidos). */
fun toggleArea(offCsv: String, area: String, enabled: Boolean): String {
    val off = parseAreas(offCsv).filter { it in HapticAreas.ids }.toMutableSet()
    if (enabled) off.remove(area) else if (area in HapticAreas.ids) off.add(area)
    return HapticAreas.ids.filter { it in off }.joinToString(",")
}

data class HapticSpec(val durationMs: Long, val amplitude: Int)

/**
 * Intensidad real de la vibración. Antes la fuerza solo "escalaba" una vibración ya débil (al máximo llegaba a la mitad de la
 * amplitud posible); ahora la fuerza elegida fija la amplitud directamente: suave ≈ 35 %, media ≈ 70 %, fuerte = 100 %.
 * La duración se mantiene corta (20–60 ms): la intensidad no se simula alargando la vibración.
 * [strength] = "light" | "medium" | "strong"; [kind] = "tick" (suave), "click" (confirma), "heavy" (acción importante).
 */
fun hapticSpec(strength: String, kind: String): HapticSpec {
    val amp = when (strength) { "light" -> 90.0; "strong" -> 255.0; else -> 180.0 }
    val dur = when (strength) { "light" -> 0.8; "strong" -> 1.25; else -> 1.0 }
    val (ms, kAmp) = when (kind) { "heavy" -> 50.0 to 1.0; "click" -> 32.0 to 1.0; else -> 20.0 to 0.8 }
    return HapticSpec((ms * dur).toLong().coerceAtLeast(5L), (amp * kAmp).toInt().coerceIn(1, 255))
}

/** Vibraciones de más de un pulso: "success" (dos toques cortos) y "error" (tres, más marcados). null = es de un solo pulso. */
data class HapticPattern(val timings: LongArray, val amplitudes: IntArray)

fun hapticPattern(strength: String, kind: String): HapticPattern? {
    val a = hapticSpec(strength, "click").amplitude
    return when (kind) {
        "success" -> HapticPattern(longArrayOf(0, 25, 60, 35), intArrayOf(0, a, 0, a))
        "error" -> HapticPattern(longArrayOf(0, 40, 50, 40, 50, 60), intArrayOf(0, a, 0, a, 0, a))
        else -> null
    }
}
