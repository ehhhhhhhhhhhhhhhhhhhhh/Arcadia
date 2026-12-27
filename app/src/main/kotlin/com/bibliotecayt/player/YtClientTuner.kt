package com.bibliotecayt.player

import android.os.SystemClock
import com.bibliotecayt.App
import com.bibliotecayt.data.CLIENT_CANDIDATES
import com.bibliotecayt.data.ClientProbe
import com.bibliotecayt.data.Strategy
import com.bibliotecayt.data.clientArg
import com.bibliotecayt.data.pickClient
import com.bibliotecayt.data.shouldStopCalibration
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Elige solo el «cliente» de YouTube con el que yt-dlp saca el audio más rápido EN ESTE teléfono: prueba varios (de a uno, con el
 * turno único de yt-dlp), exige que la URL de audio responda de verdad y se queda con el más rápido si le gana con claridad al método
 * normal. Es la misma extracción que hace la app al reproducir, así que lo medido es lo que se va a vivir.
 */
object YtClientTuner {
    private const val SAMPLE = "jNQXAC9IVRw"
    private const val TIMEOUT_S = 45L
    private val watch = Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "ytdlp-tuner").apply { isDaemon = true } }

    class Outcome(val probes: List<ClientProbe>, val picked: String?)

    private fun probe(client: String): ClientProbe {
        val pid = "tune-${System.nanoTime()}"
        val t0 = SystemClock.elapsedRealtime()
        return try {
            val url = StreamResolver.withYtSlot(pid) {
                val killer = watch.schedule(Runnable { runCatching { YoutubeDL.getInstance().destroyProcessById(pid) } }, TIMEOUT_S, TimeUnit.SECONDS)
                try {
                    val req = StreamResolver.diagRequest("https://www.youtube.com/watch?v=$SAMPLE", Strategy.YTDLP,
                        listOf("-f" to "bestaudio/best", "-g" to null), client = client)
                    YoutubeDL.getInstance().execute(req, pid, null).out.lines().map { it.trim() }.firstOrNull { it.startsWith("https://") }
                } finally { killer.cancel(false) }
            }
            val ms = SystemClock.elapsedRealtime() - t0
            when {
                url == null -> ClientProbe(client, ms, false, "sin URL de audio")
                !StreamResolver.probeUrl(url) -> ClientProbe(client, ms, false, "la URL no responde")
                else -> ClientProbe(client, ms, true)
            }
        } catch (e: Exception) {
            val ms = SystemClock.elapsedRealtime() - t0
            ClientProbe(client, ms, false, if (ms >= TIMEOUT_S * 1000 - 500) "tardó más de $TIMEOUT_S s" else (e.message ?: "falló").lineSequence().first().removePrefix("ERROR: ").take(60))
        }
    }

    /** [baselineMs]: lo que tarda el método normal (medido justo antes). Guarda la elección en los ajustes. */
    suspend fun calibrate(baselineMs: Long, onStep: (String) -> Unit = {}): Outcome = withContext(Dispatchers.IO) {
        App.engine.await()
        val probes = ArrayList<ClientProbe>()
        for ((i, c) in CLIENT_CANDIDATES.withIndex()) {
            onStep("Probando cliente ${i + 1} de ${CLIENT_CANDIDATES.size}: $c…")
            val p = probe(c)
            probes += p
            if (shouldStopCalibration(p)) break
        }
        val picked = pickClient(probes, baselineMs)
        App.settings.ytClient = picked ?: ""
        App.settings.ytClientDay = if (picked != null) (System.currentTimeMillis() / 86_400_000L).toInt() else 0
        Outcome(probes, picked)
    }
}
