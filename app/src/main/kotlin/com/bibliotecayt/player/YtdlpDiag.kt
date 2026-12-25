package com.bibliotecayt.player

import android.os.SystemClock
import com.bibliotecayt.App
import com.bibliotecayt.data.Strategy
import com.bibliotecayt.data.YtStep
import com.bibliotecayt.data.diagnoseYtdlp
import com.bibliotecayt.data.jsRuntimeDetected
import com.bibliotecayt.data.playMetrics
import com.bibliotecayt.data.verboseHighlights
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * «Medir yt-dlp»: tres mediciones seguidas que dicen DÓNDE se va el tiempo en ESTE teléfono (arranque, extracción normal, extracción
 * con un cliente que no usa JavaScript) y qué motor de JavaScript detectó yt-dlp. No descarga audio. Usa el turno único de yt-dlp,
 * así que no compite con la reproducción. El resultado queda también en el informe de diagnóstico.
 */
object YtdlpDiag {
    private const val SAMPLE = "jNQXAC9IVRw"            // el primer video de YouTube: estable y sin restricciones
    private val watch = Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "ytdlp-diag").apply { isDaemon = true } }

    private class Run(val ms: Long, val ok: Boolean, val out: String, val err: String, val note: String)

    private fun measure(label: String, timeoutS: Long, build: () -> com.yausername.youtubedl_android.YoutubeDLRequest): Run {
        val pid = "diag-${System.nanoTime()}"
        val t0 = SystemClock.elapsedRealtime()
        return try {
            StreamResolver.withYtSlot(pid) {
                val killer = watch.schedule(Runnable { runCatching { YoutubeDL.getInstance().destroyProcessById(pid) } }, timeoutS, TimeUnit.SECONDS)
                try {
                    val r = YoutubeDL.getInstance().execute(build(), pid, null)
                    Run(SystemClock.elapsedRealtime() - t0, true, r.out, r.err, "")
                } finally { killer.cancel(false) }
            }
        } catch (e: Exception) {
            val ms = SystemClock.elapsedRealtime() - t0
            Run(ms, false, "", "", if (ms >= timeoutS * 1000 - 500) "pasó el tope de $timeoutS s" else (e.message ?: e.javaClass.simpleName))
        }
    }

    suspend fun run(onStep: (String) -> Unit = {}): String = withContext(Dispatchers.IO) {
        App.engine.await()
        onStep("1/3 Arrancando yt-dlp…")
        val start = measure("arranque", 60) { StreamResolver.diagRequest(null, Strategy.YTDLP, listOf("--version" to null)) }
        onStep("2/3 Extrayendo una canción (método normal)…")
        val full = measure("normal", 90) {
            StreamResolver.diagRequest("https://www.youtube.com/watch?v=$SAMPLE", Strategy.YTDLP, listOf("-v" to null, "-g" to null))
        }
        onStep("3/3 Extrayendo con un cliente sin JavaScript…")
        val noJs = measure("sin JS", 60) {
            StreamResolver.diagRequest("https://www.youtube.com/watch?v=$SAMPLE", Strategy.YTDLP,
                listOf("--extractor-args" to "youtube:player_client=android_vr", "-g" to null))
        }
        val banner = full.err
        val lines = diagnoseYtdlp(YtStep("arranque", start.ms, start.ok, start.note), YtStep("normal", full.ms, full.ok, full.note),
            YtStep("sin JS", noJs.ms, noJs.ok, noJs.note), jsRuntimeDetected(banner))
        val sb = StringBuilder()
        sb.append("Arranque: ${start.ms} ms${if (start.ok) "" else " (falló: ${start.note})"}\n")
        sb.append("Extracción normal: ${full.ms} ms${if (full.ok) "" else " (falló: ${full.note})"}\n")
        sb.append("Extracción sin JavaScript: ${noJs.ms} ms${if (noJs.ok) "" else " (falló: ${noJs.note})"}\n")
        sb.append("Motor de JavaScript pedido por la app: ${StreamResolver.jsRuntimeArg ?: "ninguno (se usa lo que traiga yt-dlp)"}\n\n")
        lines.forEach { sb.append("• ").append(it).append('\n') }
        val hi = verboseHighlights(banner)
        if (hi.isNotEmpty()) { sb.append("\nEncabezado de yt-dlp:\n"); hi.forEach { sb.append(it.take(160)).append('\n') } }
        val text = sb.toString().trimEnd()
        playMetrics.ytdlpDiag = text
        text
    }
}
