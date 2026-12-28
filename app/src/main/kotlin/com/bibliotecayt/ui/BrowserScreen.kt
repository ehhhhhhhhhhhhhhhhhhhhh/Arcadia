package com.bibliotecayt.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.MutableContextWrapper
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import com.bibliotecayt.App
import com.bibliotecayt.data.Online

/** Mantiene UNA sola WebView viva: al cambiar de pestaña no se recarga ni pierde la página. */
object BrowserState {
    private const val HOME = "https://m.youtube.com"
    // User-Agent de Chrome móvil normal (el de WebView hace que YouTube se comporte raro)
    private const val UA = "Mozilla/5.0 (Linux; Android 14; Pixel 7) AppleWebKit/537.36 " +
        "(KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"

    private var web: WebView? = null
    var canBack by mutableStateOf(false); private set
    var progress by mutableIntStateOf(100); private set

    /** URL real de la página en este momento (también en la navegación interna de YouTube). */
    fun currentUrl(): String = web?.url ?: HOME

    fun back() { web?.goBack() }

    @SuppressLint("SetJavaScriptEnabled")
    private fun create(ctx: Context): WebView {
        val w = WebView(MutableContextWrapper(ctx))
        w.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            userAgentString = UA
            cacheMode = WebSettings.LOAD_DEFAULT
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(w, true)
        w.webViewClient = object : WebViewClient() {
            override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                canBack = view?.canGoBack() == true
            }

            // YouTube intenta abrir intent:// o vnd.youtube:// (app de YouTube): se ignoran para que no se cuelgue
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val scheme = request?.url?.scheme ?: return false
                return !(scheme == "http" || scheme == "https")
            }
        }
        w.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                progress = newProgress
            }
        }
        w.loadUrl(HOME)
        return w
    }

    fun attach(activityCtx: Context): WebView {
        val w = web ?: create(activityCtx).also { web = it }
        (w.context as? MutableContextWrapper)?.baseContext = activityCtx
        (w.parent as? ViewGroup)?.removeView(w)
        w.onResume()
        return w
    }

    fun detach() {
        val w = web ?: return
        (w.parent as? ViewGroup)?.removeView(w)
        w.onPause()
        (w.context as? MutableContextWrapper)?.baseContext = App.instance // no retiene la Activity
    }
}

/** Álbum / playlist: page de YouTube Music (browse/MPREb_) o link con list=OLAK.../PL.... */
private fun isCollectionUrl(u: String) =
    u.contains("music.youtube.com/browse/MPRE") || Regex("[?&]list=(OLAK|PL|FL|UU)").containsMatchIn(u)

private fun isVideoUrl(u: String) =
    u.contains("watch?v=") || u.contains("youtu.be/") || u.contains("/shorts/") || u.contains("/live/")

@Composable
fun BrowserScreen(onDownload: (String) -> Unit) {
    val ctx = LocalContext.current
    BackHandler(enabled = BrowserState.canBack && !PlayerUi.open) { BrowserState.back() }
    var choose by remember { mutableStateOf<String?>(null) }

    Box(Modifier.fillMaxSize()) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { c -> BrowserState.attach(c) },
            onRelease = { BrowserState.detach() }
        )
        if (BrowserState.progress < 100) {
            LinearProgressIndicator(
                progress = { BrowserState.progress / 100f },
                modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter)
            )
        }
        ExtendedFloatingActionButton(
            onClick = {
                val u = BrowserState.currentUrl()
                when {
                    isCollectionUrl(u) -> choose = u
                    isVideoUrl(u) -> onDownload(u)
                    else -> Toast.makeText(ctx, "Abrí un video, un álbum o una playlist para descargarlo", Toast.LENGTH_SHORT).show()
                }
            },
            icon = { Icon(Icons.Default.Download, null) },
            text = { Text("Descargar") },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp)
        )
    }
    choose?.let { u ->
        AlertDialog(
            onDismissRequest = { choose = null },
            title = { Text("¿Qué querés descargar?") },
            text = { Text("Esta página es un álbum o una lista. Podés bajar todas las canciones (con título, artista y álbum) o solo el video que estás viendo.") },
            confirmButton = { TextButton(onClick = { choose = null; Online.downloadCollection(u) }) { Text("Álbum / lista completa") } },
            dismissButton = {
                if (isVideoUrl(u)) TextButton(onClick = { choose = null; onDownload(u) }) { Text("Solo este video") }
                else TextButton(onClick = { choose = null }) { Text("Cancelar") }
            }
        )
    }
}
