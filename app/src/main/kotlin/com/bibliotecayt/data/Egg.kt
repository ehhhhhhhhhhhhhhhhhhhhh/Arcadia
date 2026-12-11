package com.bibliotecayt.data

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import com.bibliotecayt.App
import com.bibliotecayt.MainActivity
import com.bibliotecayt.player.PlayerController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Calendar

/**
 * Sorpresa escondida (se enciende en Ajustes → Mantenimiento tocando 🥚 diez veces seguidas).
 * Cada 7 de mayo a las 00:00 busca en YouTube "Celebration" de Kool & The Gang y la reproduce en segundo plano a todo volumen.
 */
object Egg {
    const val ACTION = "com.bibliotecayt.EGG"
    private const val QUERY = "Celebration Kool & The Gang"

    fun nextMay7(now: Long): Long = nextMay7At(now)

    private fun pending(ctx: Context): PendingIntent =
        PendingIntent.getBroadcast(ctx, 77, Intent(ctx, EggReceiver::class.java).setAction(ACTION), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    /** Programa (o reprograma) la alarma. Si la sorpresa está apagada no hace nada. */
    fun schedule(ctx: Context) {
        if (!App.settings.egg) return
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val show = PendingIntent.getActivity(ctx, 78, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        // setAlarmClock es exacta, no necesita permiso especial y Android deja arrancar la reproducción desde ella
        runCatching { am.setAlarmClock(AlarmManager.AlarmClockInfo(nextMay7(System.currentTimeMillis()), show), pending(ctx)) }
    }

    fun cancel(ctx: Context) {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        runCatching { am.cancel(pending(ctx)) }
    }

    /** Elige la canción correcta entre los resultados (artista Kool & The Gang, título Celebration, sin remix/en vivo). */
    fun pick(results: List<Remote>): Remote? =
        results.firstOrNull { norm(it.title) == "celebration" && norm(it.artist).contains("kool") && versionPenalty(it, QUERY) == 0 }
            ?: results.firstOrNull { norm(it.title).startsWith("celebration") && norm(it.artist).contains("kool") }
            ?: results.firstOrNull { norm(it.title).contains("celebration") }
            ?: results.firstOrNull()

    suspend fun play(ctx: Context) {
        val r = pick(runCatching { Online.search(QUERY) }.getOrDefault(emptyList())) ?: return
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        runCatching { am.setStreamVolume(AudioManager.STREAM_MUSIC, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC), 0) }
        PlayerController.connect(ctx.applicationContext)
        withContext(Dispatchers.Main) { PlayerController.playRemote(listOf(r), 0) }
    }
}

/** Dispara la sorpresa y se vuelve a programar para el año siguiente; también reprograma después de reiniciar el celular. */
class EggReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        App.scope.launch {
            try {
                if (App.settings.egg) {
                    Egg.schedule(context)
                    if (intent.action == Egg.ACTION) withTimeoutOrNull(25_000) { Egg.play(context); delay(2000) }
                }
            } finally { pending.finish() }
        }
    }
}
