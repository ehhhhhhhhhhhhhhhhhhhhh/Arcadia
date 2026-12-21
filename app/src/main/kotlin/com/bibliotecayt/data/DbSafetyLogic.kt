package com.bibliotecayt.data

/*
 * Copia de seguridad de la base de datos ANTES de abrirla con una versión nueva de la app (puro: se prueba en la JVM).
 * Es la red de seguridad para cualquier migración de Room: si algo sale mal, la copia previa a la actualización sigue ahí.
 */

/** ¿Hay que copiar? Solo si ya había una versión anterior de la app corriendo y la actual es distinta. */
fun needsDbBackup(lastRunCode: Int, currentCode: Int, dbExists: Boolean): Boolean =
    dbExists && lastRunCode > 0 && currentCode != lastRunCode

/** Nombre de la carpeta de la copia: «v7-a-v8». */
fun dbBackupFolder(fromCode: Int, toCode: Int): String = "v$fromCode-a-v$toCode"

/** Qué carpetas de copias borrar para conservar solo las [keep] más recientes (por orden de nombre numérico del destino). */
fun backupsToPrune(folders: List<String>, keep: Int = 2): List<String> {
    fun key(f: String) = Regex("^v(\\d+)-a-v(\\d+)$").matchEntire(f)?.let { it.groupValues[2].toInt() * 100000 + it.groupValues[1].toInt() }
    val valid = folders.filter { key(it) != null }.sortedByDescending { key(it) }
    return valid.drop(keep.coerceAtLeast(1))
}

/** ¿Alcanza el espacio libre para la copia? (tamaño de la base ×1,2 + margen) */
fun dbBackupFits(dbBytes: Long, freeBytes: Long): Boolean = freeBytes >= dbBytes + dbBytes / 5 + 16L * 1024 * 1024
