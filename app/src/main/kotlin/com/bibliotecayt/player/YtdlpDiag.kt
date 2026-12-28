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
 * «Medir y optimizar yt-dlp»: mide el arranque y la extracción normal en ESTE teléfono, prueba varios clientes de YouTube y deja elegido
 * el más rápido que de verdad sirve; dice además qué motor de JavaScript detectó yt-dlp. No descarga audio. Usa el turno único de yt-dlp,
 * así que no compite con la reproducción. El resultado queda también en el informe de diagnóstico.
 */
object YtdlpDiag {
    private const val SAMPLE = "jNQXAC9IVRw"            // el primer video de YouTube: estable y sin restricciones
    private val watch = Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "ytdlp-diag").apply { isDaemon = true } }

    private class Run(val ms: Long, val ok: Boolean, val out: String, val err: String, val note: String, val interrupted: Boolean = false)

    private fun measure(label: String, timeoutS: Long, build: () -> com.yausername.youtubedl_android.YoutubeDLRequest): Run {
        val pid = "diag-${System.nanoTime()}"
        var t0 = SystemClock.elapsedRealtime()
        return try {
            StreamResolver.withYtSlot(pid) {
                t0 = SystemClock.elapsedRealtime()               // el reloj corre desde que yt-dlp tiene el turno (la espera no cuenta)
                val killer = watch.schedule(Runnable { runCatching { YoutubeDL.getInstance().destroyProcessById(pid) } }, timeoutS, TimeUnit.SECONDS)
                try {
                    val r = YoutubeDL.getInstance().execute(build(), pid, null)
                    Run(SystemClock.elapsedRealtime() - t0, true, r.out, r.err, "")
                } finally { killer.cancel(false) }
            }
        } catch (e: ResolveCancelled) {
            Run(0, false, "", "", "interrumpido", interrupted = true)
        } catch (e: YtBusy) {
            Run(0, false, "", "", "ocupado", interrupted = true)
        } catch (e: Exception) {
            val ms = SystemClock.elapsedRealtime() - t0
            Run(ms, false, "", "", if (ms >= timeoutS * 1000 - 500) "pasó el tope de $timeoutS s" else com.bibliotecayt.data.shortYtError(e.message ?: e.javaClass.simpleName))
        }
    }

    private const val INTERRUPTED = "La medición no se pudo completar: se estaban pidiendo canciones y yt-dlp tuvo que atenderlas primero " +
        "(la reproducción siempre pasa antes). No se cambió ningún ajuste.\n\nPausá la música, esperá unos segundos y volvé a medir."

    suspend fun run(onStep: (String) -> Unit = {}): String = withContext(Dispatchers.IO) {
        App.engine.await()
        onStep("1/3 Arrancando yt-dlp…")
        val start = measure("arranque", 60) { StreamResolver.diagRequest(null, Strategy.YTDLP, listOf("--version" to null)) }
        if (start.interrupted) return@withContext INTERRUPTED.also { playMetrics.ytdlpDiag = it }
        onStep("2/3 Extrayendo una canción (método normal)…")
        val full = measure("normal", 90) {
            StreamResolver.diagRequest("https://www.youtube.com/watch?v=$SAMPLE", Strategy.YTDLP, listOf("-v" to null, "-g" to null))
        }
        if (full.interrupted) return@withContext INTERRUPTED.also { playMetrics.ytdlpDiag = it }
        onStep("3/3 Buscando el cliente más rápido…")
        val out = try { YtClientTuner.calibrate(if (full.ok) full.ms else 30_000L) { onStep("3/3 $it") } }
            catch (e: YtClientTuner.TuneInterrupted) { return@withContext INTERRUPTED.also { playMetrics.ytdlpDiag = it } }
        val banner = full.err
        val lines = diagnoseYtdlp(YtStep("arranque", start.ms, start.ok, start.note), YtStep("normal", full.ms, full.ok, full.note),
            out.probes, out.picked, jsRuntimeDetected(banner))
        val sb = StringBuilder()
        sb.append("Arranque: ${start.ms} ms${if (start.ok) "" else " (falló: ${start.note})"}\n")
        sb.append("Extracción normal: ${full.ms} ms${if (full.ok) "" else " (falló: ${full.note})"}\n\n")
        lines.forEach { sb.append("• ").append(it).append('\n') }
        val hi = verboseHighlights(banner)
        if (hi.isNotEmpty()) { sb.append("\nEncabezado de yt-dlp:\n"); hi.forEach { sb.append(it.take(160)).append('\n') } }
        val text = sb.toString().trimEnd()
        playMetrics.ytdlpDiag = text
        text
    }
}
