package com.bibliotecayt

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bibliotecayt.data.extractUrl
import com.bibliotecayt.ui.AppRoot
import com.bibliotecayt.ui.AppTheme

/** Link recibido desde otra app (Compartir -> Arcadia). */
object Shared {
    var url by mutableStateOf<String?>(null)
}

class MainActivity : ComponentActivity() {
    private val notifPerm =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        instance = this
        handle(intent)
        setContent { AppTheme { com.bibliotecayt.ui.LaunchSplashHost { AppRoot() } } }
    }

    /** Notificación del reproductor (Android 13+): se pide la primera vez que suena algo, no al abrir la app. */
    fun askNotificationsOnce() {
        if (Build.VERSION.SDK_INT < 33) return
        val sp = getSharedPreferences("settings", MODE_PRIVATE)
        if (sp.getBoolean("notif_asked", false)) return
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED) return
        sp.edit().putBoolean("notif_asked", true).apply()
        notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    override fun onDestroy() { if (instance === this) instance = null; super.onDestroy() }

    companion object { @Volatile var instance: MainActivity? = null }

    override fun onResume() {
        super.onResume()
        // volvió de «Instalar apps desconocidas»: seguir con la instalación ya verificada
        if (com.bibliotecayt.download.UpdateUi.needsInstallPermission && com.bibliotecayt.download.AppUpdater.canInstall()) com.bibliotecayt.download.AppUpdater.install()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handle(intent)
    }

    private fun handle(i: Intent?) {
        val text = when (i?.action) {
            Intent.ACTION_SEND -> i.getStringExtra(Intent.EXTRA_TEXT)
            Intent.ACTION_VIEW -> i.dataString
            else -> null
        }
        extractUrl(text)?.let { Shared.url = it }
        i?.getStringExtra("tab")?.let { com.bibliotecayt.data.Nav.goTo(it) }
        i?.getStringExtra("froom")?.let { com.bibliotecayt.data.FroomNav.pending = it; i.removeExtra("froom") }
    }
}
