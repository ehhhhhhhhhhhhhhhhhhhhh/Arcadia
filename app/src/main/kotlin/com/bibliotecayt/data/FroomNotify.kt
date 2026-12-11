package com.bibliotecayt.data

import android.app.PendingIntent
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.bibliotecayt.App
import com.bibliotecayt.MainActivity
import com.bibliotecayt.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.TimeZone

/** Período de Froom que hay que abrir (lo deja MainActivity al tocar el aviso; AppRoot lo muestra y lo limpia). */
object FroomNav {
    var pending by mutableStateOf<String?>(null)
}

/**
 * Aviso de "tu resumen está listo". No hay tareas programadas en segundo plano (para cuidar la batería):
 * se revisa a lo sumo una vez por día, cuando abrís la app o cuando empieza una canción mientras escuchás música.
 * Solo si lo prendiste en Ajustes y el historial detallado está activo.
 */
object FroomNotify {
    private const val CHANNEL = "froom"
    private const val ID = 7001
    private var lastCheckDay = -1L

    fun check() {
        val s = App.settings
        if (!s.froomNotify || !s.logHistory) return
        val now = System.currentTimeMillis()
        val day = now / 86_400_000L
        if (day == lastCheckDay) return
        lastCheckDay = day
        val offer = froomOffer(now, TimeZone.getDefault(), s.froomOffered) ?: return
        if (!NotificationManagerCompat.from(App.instance).areNotificationsEnabled()) return
        App.scope.launch {
            val range = froomRange(offer.period, now)
            val plays = withContext(Dispatchers.IO) {
                val d = App.db.dao()
                if (range == null) d.logAll().size else d.logBetween(range.first, range.second).size
            }
            s.froomOffered = offer.key                 // se marca igual: sin reproducciones suficientes no se vuelve a revisar
            if (plays >= 5) post(offer, plays)
        }
    }

    private fun post(o: FroomOffer, plays: Int) {
        val ctx = App.instance
        val nm = NotificationManagerCompat.from(ctx)
        nm.createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL, NotificationManagerCompat.IMPORTANCE_LOW)
                .setName("Resúmenes de Arcadia Froom").setDescription("Aviso cuando tu resumen del mes o del año está listo").build()
        )
        val intent = Intent(ctx, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra("froom", o.period.id)
        val pi = PendingIntent.getActivity(ctx, ID, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(com.bibliotecayt.ui.v("Arcadia Froom") + " · " + o.title.removePrefix("Tu resumen de ").let { "Tu resumen de $it" })
            .setContentText("Escuchaste $plays canciones. Tocá para verlo.")
            .setContentIntent(pi).setAutoCancel(true).setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        runCatching { nm.notify(ID, n) }
    }
}
