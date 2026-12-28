package com.bibliotecayt.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.media3.common.Player
import com.bibliotecayt.App
import com.bibliotecayt.MainActivity
import com.bibliotecayt.R
import com.bibliotecayt.data.Covers
import com.bibliotecayt.data.widgetBgColor
import com.bibliotecayt.data.widgetContentColor
import com.bibliotecayt.data.widgetTextScale
import com.bibliotecayt.ui.ArcadiaPalette
import com.bibliotecayt.data.Playlists
import com.bibliotecayt.data.Remote
import com.bibliotecayt.data.Store
import com.bibliotecayt.data.toast
import com.bibliotecayt.player.PlayerController
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Widgets: chico (portada, título y 3 botones), grande (portada grande, ♥, aleatorio), mini y portada. */
class SmallWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) = PlayerWidgets.refreshAll(context)
}

class BigWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) = PlayerWidgets.refreshAll(context)
}

/** Mini: portada, play y siguiente en poco espacio. */
class MiniWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) = PlayerWidgets.refreshAll(context)
}

/** Portada grande con título y play. */
class CoverWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) = PlayerWidgets.refreshAll(context)
}

/** Botones de los widgets. */
class WidgetReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val pending = goAsync()
        PlayerController.connect(context.applicationContext)
        App.scope.launch {
            try {
                when (action) {
                    PlayerWidgets.A_TOGGLE -> PlayerController.toggle()
                    PlayerWidgets.A_NEXT -> PlayerController.next()
                    PlayerWidgets.A_PREV -> PlayerController.prev()
                    PlayerWidgets.A_SHUFFLE -> { PlayerController.toggleShuffle(); delay(400) }
                    PlayerWidgets.A_LIKE -> PlayerWidgets.likeCurrent()
                }
                delay(1200)          // tiempo para que el reproductor se conecte y aplique el comando
                PlayerWidgets.refreshAll(context)
            } finally { pending.finish() }
        }
    }
}

object PlayerWidgets {
    const val A_TOGGLE = "com.bibliotecayt.widget.TOGGLE"
    const val A_NEXT = "com.bibliotecayt.widget.NEXT"
    const val A_PREV = "com.bibliotecayt.widget.PREV"
    const val A_SHUFFLE = "com.bibliotecayt.widget.SHUFFLE"
    const val A_LIKE = "com.bibliotecayt.widget.LIKE"

    private fun sp(ctx: Context) = ctx.applicationContext.getSharedPreferences("widget", Context.MODE_PRIVATE)
    private var bmp: Bitmap? = null
    private var bmpFor: String = ""

    /** Alfa del fondo 0..255 a partir del ajuste (0 % transparente … 100 % sólido). */
    fun alphaFor(percent: Int): Int = com.bibliotecayt.data.widgetAlphaValue(percent)

    /** Lo llama el servicio cada vez que cambia la canción o el estado. */
    fun refresh(ctx: Context, player: Player) {
        val md = player.currentMediaItem?.mediaMetadata
        sp(ctx).edit()
            .putString("title", md?.title?.toString() ?: "")
            .putString("artist", md?.artist?.toString() ?: "")
            .putString("art", md?.artworkUri?.toString() ?: "")
            .putString("vid", md?.extras?.getString("vid") ?: "")
            .putBoolean("playing", player.isPlaying)
            .apply()
        refreshAll(ctx)
        if (LyricsWidgets.active(ctx)) LyricsWidgets.full(ctx)
    }

    enum class Kind(val cls: Class<*>) { SMALL(SmallWidget::class.java), BIG(BigWidget::class.java), MINI(MiniWidget::class.java), COVER(CoverWidget::class.java) }

    fun refreshAll(ctx: Context) {
        val c = ctx.applicationContext
        val mgr = AppWidgetManager.getInstance(c)
        val ids = Kind.values().associateWith { mgr.getAppWidgetIds(ComponentName(c, it.cls)) }
        if (ids.values.all { it.isEmpty() }) return
        val art = sp(c).getString("art", "") ?: ""
        draw(c, mgr, ids)
        if (art.isNotBlank() && art != bmpFor) {
            App.scope.launch {
                val b = runCatching { Covers.load(art)?.let { Bitmap.createScaledBitmap(it, 300, 300, true) } }.getOrNull()
                bmp = b; bmpFor = art
                draw(c, mgr, ids)
            }
        } else if (art.isBlank()) { bmp = null; bmpFor = "" }
    }

    private fun draw(c: Context, mgr: AppWidgetManager, ids: Map<Kind, IntArray>) {
        for ((k, list) in ids) if (list.isNotEmpty()) mgr.updateAppWidget(list, build(c, k))
    }

    private fun action(c: Context, a: String, code: Int): PendingIntent =
        PendingIntent.getBroadcast(c, code, Intent(c, WidgetReceiver::class.java).setAction(a), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private fun build(c: Context, kind: Kind): RemoteViews {
        val p = sp(c)
        val st = App.settings
        val layout = when (kind) { Kind.SMALL -> R.layout.widget_small; Kind.BIG -> R.layout.widget_big; Kind.MINI -> R.layout.widget_mini; Kind.COVER -> R.layout.widget_cover }
        val rv = RemoteViews(c.packageName, layout)
        val hasText = kind != Kind.MINI
        val bg = widgetBgColor(st.widgetBg)
        val ink = widgetContentColor(bg)
        val inkSoft = (ink and 0x00FFFFFF) or 0xCC000000.toInt()
        val scale = widgetTextScale(st.widgetText)

        // fondo: color, esquinas y transparencia (solo el fondo; la portada y las letras quedan nítidas)
        rv.setImageViewResource(R.id.w_bg, if (st.widgetCorners == "square") R.drawable.widget_bg_square else R.drawable.widget_bg)
        rv.setInt(R.id.w_bg, "setColorFilter", bg)
        rv.setInt(R.id.w_bg, "setImageAlpha", alphaFor(st.widgetAlpha))

        if (hasText) {
            val title = p.getString("title", "") ?: ""
            val (tSp, aSp) = when (kind) { Kind.BIG -> 16f to 13f; else -> 14f to 12f }
            rv.setTextViewText(R.id.w_title, title.ifBlank { "Nada sonando" })
            rv.setTextColor(R.id.w_title, ink)
            rv.setTextViewTextSize(R.id.w_title, TypedValue.COMPLEX_UNIT_SP, tSp * scale)
            rv.setTextViewText(R.id.w_artist, if (title.isBlank()) "Tocá para abrir la biblioteca" else (p.getString("artist", "") ?: ""))
            rv.setTextColor(R.id.w_artist, inkSoft)
            rv.setTextViewTextSize(R.id.w_artist, TypedValue.COMPLEX_UNIT_SP, aSp * scale)
            rv.setViewVisibility(R.id.w_artist, if (st.widgetArtist) View.VISIBLE else View.GONE)
        }
        rv.setImageViewResource(R.id.w_play, if (p.getBoolean("playing", false)) R.drawable.ic_w_pause else R.drawable.ic_w_play)
        rv.setInt(R.id.w_play, "setColorFilter", ink)
        rv.setOnClickPendingIntent(R.id.w_play, action(c, A_TOGGLE, 1))
        if (kind != Kind.COVER) {
            rv.setOnClickPendingIntent(R.id.w_next, action(c, A_NEXT, 2))
            rv.setInt(R.id.w_next, "setColorFilter", ink)
        }
        if (kind == Kind.SMALL || kind == Kind.BIG) {
            rv.setOnClickPendingIntent(R.id.w_prev, action(c, A_PREV, 3))
            rv.setInt(R.id.w_prev, "setColorFilter", ink)
        }
        val b = bmp
        if (b != null && bmpFor == (p.getString("art", "") ?: "")) rv.setImageViewBitmap(R.id.w_cover, b) else rv.setImageViewResource(R.id.w_cover, R.drawable.ic_app)
        if (kind == Kind.BIG) {
            val vid = p.getString("vid", "") ?: ""
            val liked = vid.isNotBlank() && vid in Store.likedIds.value
            rv.setViewVisibility(R.id.w_shuffle, if (st.widgetShuffle) View.VISIBLE else View.GONE)
            rv.setViewVisibility(R.id.w_like, if (st.widgetLike) View.VISIBLE else View.GONE)
            rv.setOnClickPendingIntent(R.id.w_shuffle, action(c, A_SHUFFLE, 4))
            rv.setOnClickPendingIntent(R.id.w_like, action(c, A_LIKE, 5))
            rv.setImageViewResource(R.id.w_like, if (liked) R.drawable.ic_heart_filled else R.drawable.ic_heart)
            rv.setInt(R.id.w_like, "setColorFilter", if (liked) ArcadiaPalette.LOGO_CORAL else ink)
            rv.setInt(R.id.w_shuffle, "setColorFilter", ink)
            rv.setInt(R.id.w_shuffle, "setImageAlpha", if (PlayerController.shuffle) 255 else 140)
        }
        val open = PendingIntent.getActivity(c, 10, Intent(c, MainActivity::class.java).putExtra("tab", "player")
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        rv.setOnClickPendingIntent(R.id.w_cover, open)
        if (hasText) rv.setOnClickPendingIntent(R.id.w_text, open)
        return rv
    }

    /** ♥ de la canción que suena (lo usa el botón del widget grande). */
    suspend fun likeCurrent() {
        val p = sp(App.instance)
        val vid = p.getString("vid", "") ?: ""
        if (vid.isBlank()) return
        Playlists.toggleLike(Remote(vid, p.getString("title", "") ?: "", p.getString("artist", "") ?: "", null, 0L, p.getString("art", "") ?: ""))
    }

    /** Pide a Android que agregue el widget a la pantalla de inicio (Android 8+). */
    fun pin(ctx: Context, kind: Kind) {
        val mgr = AppWidgetManager.getInstance(ctx)
        if (Build.VERSION.SDK_INT >= 26 && mgr.isRequestPinAppWidgetSupported) {
            mgr.requestPinAppWidget(ComponentName(ctx, kind.cls), null, null)
        } else toast("Tu launcher no lo permite desde acá: mantené apretada la pantalla de inicio → Widgets")
    }
}
