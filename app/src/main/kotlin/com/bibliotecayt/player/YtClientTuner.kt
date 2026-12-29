package com.bibliotecayt.player

import android.os.SystemClock
import com.bibliotecayt.App
import com.bibliotecayt.data.AutoTune
import com.bibliotecayt.data.CLIENT_CANDIDATES
import com.bibliotecayt.data.ClientProbe
import com.bibliotecayt.data.Strategy
import com.bibliotecayt.data.autoTuneDecision
import com.bibliotecayt.data.clientArg
import com.bibliotecayt.data.clientIsStale
import com.bibliotecayt.data.Net
import com.bibliotecayt.data.NetFeature
import com.bibliotecayt.data.NetPolicy
import com.bibliotecayt.data.pickClient
import com.bibliotecayt.data.shouldStopCalibration
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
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

    /** La medición se cortó porque se pidieron canciones (o yt-dlp estuvo ocupado): no dice nada del cliente. */
    class TuneInterrupted(msg: String) : java.io.IOException(msg)

    /** null = lo cortó una canción que se pidió (no es un fallo del cliente: la medición se descarta). */
    private fun probe(client: String): ClientProbe? {
        val pid = "tune-${System.nanoTime()}"
        var t0 = SystemClock.elapsedRealtime()
        return try {
            val url = StreamResolver.withYtSlot(pid) {
                t0 = SystemClock.elapsedRealtime()                 // el reloj corre desde que yt-dlp tiene el turno, no desde que se pidió
                val killer = watch.schedule(Runnable { runCatching { YoutubeDL.getInstance().destroyProcessById(pid) } }, TIMEOUT_S, TimeUnit.SECONDS)
                try {
                    val req = StreamResolver.diagRequest("https://www.youtube.com/watch?v=$SAMPLE", Strategy.YTDLP,
                        listOf("-g" to null), client = client)          // mismo formato que usa el reproductor
                    YoutubeDL.getInstance().execute(req, pid, null).out.lines().map { it.trim() }.firstOrNull { it.startsWith("https://") }
                } finally { killer.cancel(false) }
            }
            val ms = SystemClock.elapsedRealtime() - t0
            when {
                url == null -> ClientProbe(client, ms, false, "sin URL de audio")
                !StreamResolver.probeUrl(url) -> ClientProbe(client, ms, false, "la URL no responde")
                else -> ClientProbe(client, ms, true)
            }
        } catch (e: ResolveCancelled) {
            null
        } catch (e: YtBusy) {
            null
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
            val p = probe(c) ?: throw TuneInterrupted("La medición se interrumpió porque se pidió una canción")
            probes += p
            if (shouldStopCalibration(p)) break
        }
        val picked = pickClient(probes, baselineMs)
        // un cliente que pasó el tope con el teléfono ocupado no es una medición limpia: no se sella para volver a medir en el próximo arranque
        val clean = probes.none { !it.ok && it.note.startsWith("tardó más de") }
        if (picked != null || clean) {
            App.settings.ytClient = picked ?: ""
            App.settings.ytClientDay = today()      // también si no ganó ninguno: así no se repite en cada arranque
        }
        Outcome(probes, picked)
    }

    private fun today(): Int = (System.currentTimeMillis() / 86_400_000L).toInt()

    /** Extracción normal (clientes por defecto) para tener con qué comparar. null = la cortó una canción pedida. */
    private fun measureDefault(): Long? {
        val pid = "tune-base-${System.nanoTime()}"
        var t0 = SystemClock.elapsedRealtime()
        return try {
            StreamResolver.withYtSlot(pid) {
                t0 = SystemClock.elapsedRealtime()
                val killer = watch.schedule(Runnable { runCatching { YoutubeDL.getInstance().destroyProcessById(pid) } }, 90, TimeUnit.SECONDS)
                try { YoutubeDL.getInstance().execute(StreamResolver.diagRequest("https://www.youtube.com/watch?v=$SAMPLE", Strategy.YTDLP, listOf("-g" to null)), pid, null) } finally { killer.cancel(false) }
            }
            SystemClock.elapsedRealtime() - t0
        } catch (e: ResolveCancelled) { null } catch (e: YtBusy) { null } catch (e: Exception) { 30_000L }     // si el método normal ni siquiera anda, cualquier cliente que sirva es mejor
    }

    @Volatile private var autoStarted = false

    /**
     * Medición automática y silenciosa: una vez por arranque (y solo si hace falta) mide el método normal y prueba los clientes cuando
     * NADA suena ni se está resolviendo, y deja elegido el más rápido. Se puede apagar en Ajustes. Si una canción pedida la interrumpe,
     * se descarta y se reintenta más tarde (la reproducción siempre pasa primero).
     */
    fun scheduleAuto() {
        if (autoStarted) return
        autoStarted = true
        Thread({
            try {
                Thread.sleep(90_000)                                            // primero que la app se asiente
                var tries = 0
                while (true) {
                    val busy = StreamResolver.isBusy() ||
                        (App.instance.getSystemService(android.media.AudioManager::class.java)?.isMusicActive == true)
                    val net = NetPolicy.allowed(NetFeature.STREAM) && Net.hasNetwork()
                    when (autoTuneDecision(App.settings.ytAuto, clientIsStale(App.settings.ytClientDay, today()), StreamResolver.usesYtdlp(), net, busy, tries)) {
                        AutoTune.STOP -> return@Thread
                        AutoTune.WAIT -> { tries++; Thread.sleep(120_000) }
                        AutoTune.RUN -> {
                            val base = measureDefault()
                            val done = base != null && runCatching { runBlocking { calibrate(base) } }.isSuccess
                            if (done) return@Thread
                            tries++; Thread.sleep(120_000)
                        }
                    }
                }
            } catch (e: Throwable) { /* es una optimización: si algo falla no pasa nada */ }
        }, "ytdlp-autotune").apply { isDaemon = true; priority = Thread.MIN_PRIORITY }.start()
    }
}
