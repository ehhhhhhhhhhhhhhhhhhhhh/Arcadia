package com.bibliotecayt.data

// Lógica pura (sin Android) de la navegación por pestañas. Se prueba en la JVM.
//
// Causa raíz de los bugs de la barra inferior (versión anterior):
//  1) la pestaña marcada vivía en TRES lugares (una variable, la página del pager y los pedidos de Nav) y se
//     sincronizaban con una lambda que se quedaba con la lista de pestañas vieja: al ocultar, mostrar o reordenar
//     pestañas en Ajustes, la página se traducía con la lista equivocada y saltaba a otra pestaña;
//  2) si la pestaña elegida desaparecía, se caía en silencio a la posición 0 (Recomendaciones) sin actualizar la
//     variable: el indicador quedaba "pegado" en Recomendaciones aunque se estuviera viendo otra cosa;
//  3) ir de la primera a la última pestaña animaba el paso por todas las del medio (las componía una por una).
// Ahora hay UNA sola fuente de verdad (la clave de la pestaña) y estas funciones deciden todo lo demás.

/** Qué pestaña queda marcada: la pedida si existe; si no la de inicio; si tampoco, la primera. "" si no hay ninguna. */
fun resolveTabKey(keys: List<String>, wanted: String, start: String): String = when {
    keys.isEmpty() -> ""
    wanted in keys -> wanted
    start in keys -> start
    else -> keys.first()
}

fun tabIndexOf(keys: List<String>, key: String): Int = keys.indexOf(key).let { if (it < 0) 0 else it }

/**
 * Pasos para ir de una página a otra sin pasar por todas las del medio: si están lejos, primero se salta sin animar a la
 * vecina del destino y recién ahí se anima (se ve el mismo deslizamiento corto desde el lado correcto).
 * Devuelve (salto previo o null, página final).
 */
fun pagerSteps(from: Int, to: Int): Pair<Int?, Int> {
    val d = to - from
    return if (kotlin.math.abs(d) <= 1) null to to else (if (d > 0) to - 1 else to + 1) to to
}

// ---------------------------------------------------------------- nombres de pestañas
const val TAB_NAME_MAX = 18

private fun cleanName(s: String): String = s.replace(';', ' ').replace('=', ' ').replace('\n', ' ').trim().take(TAB_NAME_MAX).trim()

/** "clave=Nombre;clave=Nombre" → mapa. Ignora basura y nombres vacíos. */
fun parseTabNames(s: String): Map<String, String> {
    val out = LinkedHashMap<String, String>()
    s.split(';').forEach { part ->
        val i = part.indexOf('=')
        if (i > 0) {
            val k = part.substring(0, i).trim()
            val v = cleanName(part.substring(i + 1))
            if (k.isNotEmpty() && v.isNotEmpty()) out[k] = v
        }
    }
    return out
}

fun encodeTabNames(m: Map<String, String>): String =
    m.entries.filter { it.key.isNotBlank() && cleanName(it.value).isNotEmpty() }.joinToString(";") { it.key + "=" + cleanName(it.value) }

/** Nombre a mostrar: el elegido por el usuario o, si no hay (o quedó vacío), el original. */
fun tabLabel(key: String, default: String, names: Map<String, String>): String = names[key]?.takeIf { it.isNotBlank() } ?: default

/** Cambia el nombre de una pestaña. Vacío o igual al original = vuelve al nombre original. */
fun withTabName(names: Map<String, String>, key: String, default: String, newName: String): Map<String, String> {
    val n = cleanName(newName)
    val m = LinkedHashMap(names)
    if (n.isEmpty() || n == default) m.remove(key) else m[key] = n
    return m
}

// ---------------------------------------------------------------- diseño de la barra
object NavDesign {
    const val COMPACT = "compact"     // todas las pestañas a la vista, repartidas parejo, solo íconos
    const val CLASSIC = "classic"     // el diseño actual, con un indicador más discreto
    const val MODERN = "modern"       // barra flotante redondeada; la pestaña activa se expande con su nombre
    val all = listOf(COMPACT, CLASSIC, MODERN)
    fun valid(s: String) = if (s in all) s else CLASSIC
}

/** Ancho que le toca a cada pestaña en el diseño compacto (en dp) para que entren todas sin desplazar. */
fun compactCell(totalWidthDp: Int, count: Int): Int = if (count <= 0) totalWidthDp else totalWidthDp / count

/** ¿Entran todas con un mínimo de [minDp] por pestaña? Si no, el compacto reduce íconos en vez de desplazarse. */
fun compactFits(totalWidthDp: Int, count: Int, minDp: Int = 36): Boolean = count <= 0 || totalWidthDp / count >= minDp

/** Pestaña con la que arranca la app: "last" = la última que usaste, "home" = Inicio, otro = la pestaña fija elegida. */
fun startKeyFor(mode: String, startTab: String, lastTab: String): String = when (mode) {
    "last" -> lastTab.ifBlank { startTab }
    "home" -> "home"
    else -> startTab
}
