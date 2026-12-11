package com.bibliotecayt.data

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/* Reglas de la copia de seguridad (parte pura, probada en la JVM). */

/** Versión del formato. 1 y 2: las copias anteriores (siguen pudiéndose restaurar). 3: agrega fecha, versión y deja afuera lo propio de cada celular. */
const val BACKUP_VERSION = 3

/** Ajustes que no tiene sentido llevar a otro celular (o a una reinstalación): el permiso de la carpeta elegida se pierde. */
private val SKIP_KEYS = setOf("downloadDir", "lastUpdateMs", "cacheUsed")

fun backupKeyAllowed(key: String): Boolean = key !in SKIP_KEYS && !key.startsWith("_")

/** Nombre del archivo con la fecha, para no pisar copias anteriores: arcadia-copia-20261209-1530.json */
fun backupFileName(nowMs: Long): String = "arcadia-copia-" + SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date(nowMs)) + ".json"

/** null = se puede restaurar; si no, el motivo en palabras. */
fun backupProblem(version: Int, hasAnyData: Boolean): String? = when {
    version > BACKUP_VERSION -> "Esta copia es de una versión más nueva de Arcadia (formato $version). Actualizá la app para restaurarla."
    !hasAnyData -> "El archivo no parece una copia de Arcadia (no tiene listas, historial ni ajustes)."
    else -> null
}
