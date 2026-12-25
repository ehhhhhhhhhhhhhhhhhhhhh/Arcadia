package com.bibliotecayt.download

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.bibliotecayt.R
import com.bibliotecayt.data.shouldAnnounceUpdate

/**
 * Android cierra la app al reemplazarla y NO la vuelve a abrir. Cuando la versión nueva queda instalada recibe este aviso:
 * si la actualización la pidió la propia app, intenta abrirse y deja una notificación «Arcadia se actualizó · tocá para abrirla»
 * (Android 10+ puede impedir abrir pantallas desde segundo plano; la notificación es el camino seguro).
 */
class PackageReplacedReceiver : BroadcastReceiver() {
    @Suppress("DEPRECATION")
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val sp = context.getSharedPreferences("arcadia_update", Context.MODE_PRIVATE)
        val pi = runCatching { context.packageManager.getPackageInfo(context.packageName, 0) }.getOrNull() ?: return
        val code = if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode.toInt() else pi.versionCode
        if (!shouldAnnounceUpdate(sp.getInt("installing_code", 0), code)) return
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP) ?: return
        runCatching { context.startActivity(launch) }
        UpdatedNotice.show(context, pi.versionName ?: "", launch)
    }
}

object UpdatedNotice {
    private const val CHANNEL = "arcadia_updated"
    private const val ID = 7102

    fun show(ctx: Context, versionName: String, launch: Intent) {
        runCatching {
            if (!NotificationManagerCompat.from(ctx).areNotificationsEnabled()) return
            if (Build.VERSION.SDK_INT >= 26) {
                ctx.getSystemService(NotificationManager::class.java)
                    ?.createNotificationChannel(NotificationChannel(CHANNEL, "Actualizaciones de Arcadia", NotificationManager.IMPORTANCE_DEFAULT))
            }
            val pi = PendingIntent.getActivity(ctx, ID, launch, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val n = NotificationCompat.Builder(ctx, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle("Arcadia se actualizó" + if (versionName.isNotBlank()) " a $versionName" else "")
                .setContentText("Tocá para abrirla. Tu música y tus ajustes siguen igual.")
                .setContentIntent(pi).setAutoCancel(true).build()
            NotificationManagerCompat.from(ctx).notify(ID, n)
        }
    }

    fun cancel(ctx: Context) { runCatching { NotificationManagerCompat.from(ctx).cancel(ID) } }
}
