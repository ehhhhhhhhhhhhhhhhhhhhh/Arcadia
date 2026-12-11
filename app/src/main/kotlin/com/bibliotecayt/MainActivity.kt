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
        if (Build.VERSION.SDK_INT >= 33) notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
        handle(intent)
        setContent { AppTheme { AppRoot() } }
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
