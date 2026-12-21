package com.bibliotecayt.data

/*
 * Diagnóstico (puro: se prueba en la JVM). Sirve para saber POR QUÉ la app se detuvo sola: si fue un error de la propia app
 * (excepción), si Android la cerró (memoria, ahorro de batería del fabricante, el usuario) o si se colgó.
 */

/** Códigos de ApplicationExitInfo.REASON_* (Android 11+). Se usan los números para no depender de la versión del SDK. */
fun exitReasonText(code: Int): String = when (code) {
    1 -> "Se cerró sola (la app pidió salir)"
    2 -> "Android la terminó con una señal (típico del ahorro de batería de algunos fabricantes o de «limpiar memoria»)"
    3 -> "Android la cerró por poca memoria"
    4 -> "Se cerró por un error de la app (excepción)"
    5 -> "Se cerró por un error nativo"
    6 -> "La app dejó de responder (ANR)"
    7 -> "No pudo iniciarse"
    8 -> "Cambió un permiso y Android la reinició"
    9 -> "Android la cerró por usar demasiados recursos"
    10 -> "La cerró el usuario desde Ajustes"
    11 -> "La detuvo el usuario («forzar detención»)"
    12 -> "Se cerró porque otra app de la que dependía se cerró"
    13 -> "Otro motivo"
    14 -> "Android congeló la app en segundo plano (Freezer)"
    15 -> "Cambió el estado del paquete"
    16 -> "Se actualizó la app"
    else -> "Motivo desconocido ($code)"
}

/** ¿Este motivo apunta a algo que se puede arreglar dentro de la app? (errores propios) */
fun exitIsAppFault(code: Int): Boolean = code == 4 || code == 5 || code == 6

/** Agrega una entrada al registro y lo recorta por el principio para que nunca pase de [maxChars]. */
fun appendLog(existing: String, entry: String, maxChars: Int = 24_000): String {
    val all = if (existing.isEmpty()) entry else existing + "\n" + entry
    if (all.length <= maxChars) return all
    val cut = all.length - maxChars
    val nl = all.indexOf('\n', cut)
    return if (nl < 0) all.takeLast(maxChars) else all.substring(nl + 1)
}

/** Una entrada legible: fecha, tipo y las primeras líneas del error (suficiente para ubicar el archivo y la línea). */
fun formatCrashEntry(atMs: Long, kind: String, throwableText: String, maxLines: Int = 14): String {
    val head = throwableText.lineSequence().take(maxLines).joinToString("\n")
    return "[$atMs] $kind\n$head"
}
