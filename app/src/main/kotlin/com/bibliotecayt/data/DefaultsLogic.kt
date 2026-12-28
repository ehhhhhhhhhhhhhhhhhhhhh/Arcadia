package com.bibliotecayt.data

/*
 * Valores de fábrica de Arcadia 6.2 SOLO para instalaciones nuevas.
 *
 * Una preferencia sin valor guardado toma el valor de fábrica actual; si en 6.2 cambia ese valor, quien ya usaba
 * Arcadia lo vería cambiar sin haber tocado nada. Por eso, al actualizar, se «congela» el valor de fábrica anterior
 * en cada preferencia que el usuario nunca guardó. Las que sí guardó no se tocan jamás.
 * Pura (sin Android): se prueba en la JVM.
 */

const val DEFAULTS_VERSION = 4

/** clave → valor de fábrica que tenía Arcadia 6.1 (los que cambian en 6.2). */
val OLD_DEFAULTS: Map<String, Any> = linkedMapOf(
    "startmode" to "ask",        // 6.2: «tab» (abre en Biblioteca → Canciones)
    "navstyle" to "tabs",        // 6.2: «classic» (menú tradicional, una sola pestaña Biblioteca)
    "libstart2" to 0,            // 6.2: 3 (Canciones)
    "playermode" to "both",      // 6.2: «overlay» (reproductor superpuesto)
    "radiomode" to "similar",    // 6.2: «artist» (solo artista)
    "artprof" to false,          // 6.2: perfiles completos con foto real
    "azindex" to false,          // 6.2: índice A–Z activado
    "albplay" to false,          // 6.2: guardar al reproducir
    "sortkey" to "title",        // 6.2: por artista
    "longpress" to "menu",       // 6.2: selección múltiple
    "albcount" to true,          // 6.2: sin cantidad de canciones como dato principal
    "lysize" to 18,              // 6.2: 25 sp
    "lyricsauto" to false,       // 6.2: buscar la letra sola
    "recosource" to "all",       // 6.2: último mes
    "recentlim" to 100           // 6.2: 0 = sin límite (se quitó el tope de 300)
)

/** 6.4: quien ya usaba Arcadia sigue con la carrera de vías que tenía; solo las instalaciones nuevas empiezan en «Only YouTube-DLP». */
val OLD_DEFAULTS_V3: Map<String, Any> = linkedMapOf(
    "engine" to "race"
)

/** 7.0: quien ya usaba Arcadia sigue viendo la pestaña Descargas si no la había ocultado; las instalaciones nuevas empiezan sin ella. */
val OLD_DEFAULTS_V4: Map<String, Any> = linkedMapOf(
    "hiddentabs" to "",
    "ryear" to false,            // 7.0: año y género se ven en las filas
    "rgenre" to false
)

/** Qué hay que escribir para conservar el comportamiento anterior. Vacío si la instalación es nueva o ya se migró. */
fun defaultsToFreeze(existingInstall: Boolean, storedKeys: Set<String>, storedVersion: Int): Map<String, Any> {
    if (storedVersion >= DEFAULTS_VERSION || !existingInstall) return emptyMap()
    val out = LinkedHashMap<String, Any>()
    if (storedVersion < 2) out.putAll(OLD_DEFAULTS)          // los valores de 6.1 solo para quien venía de 6.1 o antes
    if (storedVersion < 3) out.putAll(OLD_DEFAULTS_V3)
    if (storedVersion < 4) out.putAll(OLD_DEFAULTS_V4)
    return out.filterKeys { it !in storedKeys }
}
