package com.bibliotecayt.data

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import kotlinx.coroutines.CoroutineExceptionHandler
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Registro local de errores y de cierres de la app (no sale del celular salvo que lo compartas).
 *
 * 1) Un error no controlado en una corrutina de fondo ya NO mata la app ni la música (antes, cualquier excepción en alguno de los
 *    ~110 `launch` de fondo cerraba el proceso entero y desaparecía hasta la notificación). Se anota y se sigue.
 * 2) Un error no controlado en un hilo se anota antes de que Android cierre la app (así se sabe qué falló).
 * 3) Al abrir se leen los motivos por los que Android cerró la app la última vez (Android 11+).
 */
object CrashLog {
    private fun file(ctx: Context) = File(File(ctx.filesDir, "diag").apply { mkdirs() }, "errores.log")

    /** Para `CoroutineScope(... + CrashLog.handler)`: anota el error y deja seguir. */
    val handler = CoroutineExceptionHandler { _, e -> record("corrutina de fondo", e) }

    fun install(ctx: Context) {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching { write(ctx, "CIERRE por error no controlado en «${t.name}»", e) }
            previous?.uncaughtException(t, e)
        }
    }

    fun record(kind: String, e: Throwable) {
        val ctx = runCatching { com.bibliotecayt.App.instance }.getOrNull() ?: return
        runCatching { write(ctx, kind, e) }
    }

    @Synchronized private fun write(ctx: Context, kind: String, e: Throwable) {
        val sw = StringWriter(); e.printStackTrace(PrintWriter(sw))
        val f = file(ctx)
        val cur = if (f.exists()) f.readText() else ""
        f.writeText(appendLog(cur, formatCrashEntry(System.currentTimeMillis(), kind, sw.toString())))
    }

    fun errors(ctx: Context): String = runCatching { file(ctx).takeIf { it.exists() }?.readText().orEmpty() }.getOrDefault("")
    fun clear(ctx: Context) { runCatching { file(ctx).delete() } }

    /** Últimos motivos de cierre que registró Android (vacío antes de Android 11). */
    fun exitHistory(ctx: Context): List<String> {
        if (Build.VERSION.SDK_INT < 30) return emptyList()
        return runCatching {
            val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val fmt = SimpleDateFormat("d/M HH:mm", Locale("es"))
            am.getHistoricalProcessExitReasons(ctx.packageName, 0, 8).map {
                fmt.format(Date(it.timestamp)) + " — " + exitReasonText(it.reason) + (it.description?.takeIf { d -> d.isNotBlank() }?.let { d -> " ($d)" } ?: "")
            }
        }.getOrDefault(emptyList())
    }

    /** Todo junto, para copiar o compartir. */
    fun report(ctx: Context): String = buildString {
        append("Arcadia — diagnóstico\n")
        append("Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), ${Build.MANUFACTURER} ${Build.MODEL}\n\n")
        append("Cierres registrados por Android:\n")
        val ex = exitHistory(ctx)
        append(if (ex.isEmpty()) "(ninguno o no disponible)\n" else ex.joinToString("\n") + "\n")
        append("\nErrores de la app:\n")
        append(errors(ctx).ifBlank { "(ninguno)" })
        append("\n\nResolución de audio:\n")
        append(ResolveStats.report())
        append("\n\nReproducción y precarga (esta sesión):\n")
        append(playMetrics.report())
    }
}
