package com.bibliotecayt.data

/*
 * Arranque y avisos sin conexión. Puro: se prueba en la JVM.
 */

/** Pestañas que no sirven sin internet (recomendaciones y búsqueda en línea). */
private val ONLINE_ONLY = setOf("home", "search")

/**
 * Si la app se abre SIN conexión y la pestaña de inicio necesita internet, se arranca donde están las descargas:
 * en Listas (abre «Descargadas») si existe esa pestaña; si no, en Biblioteca. Con conexión no se toca nada.
 */
fun offlineStartKey(wanted: String, keys: List<String>, online: Boolean): String {
    if (online || wanted !in ONLINE_ONLY) return wanted
    return when {
        "lists" in keys -> "lists"
        "library" in keys -> "library"
        else -> wanted
    }
}

/** ¿Esa pestaña, abierta en su lugar, tiene que mostrar la lista «Descargadas»? */
fun opensDownloadedList(key: String): Boolean = key == "lists"
