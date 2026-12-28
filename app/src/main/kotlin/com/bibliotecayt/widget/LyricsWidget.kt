package com.bibliotecayt.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.view.View
import android.widget.RemoteViews
import androidx.media3.common.Player
import com.bibliotecayt.App
import com.bibliotecayt.MainActivity
import com.bibliotecayt.R
import com.bibliotecayt.data.Covers
import com.bibliotecayt.data.LyricRow
import com.bibliotecayt.data.WidgetLyric
import com.bibliotecayt.data.lyricRows
import com.bibliotecayt.data.widgetBgColor
import com.bibliotecayt.data.widgetContentColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Widget «Letra»: portada grande y la línea de la letra que suena (sincronizada). Se puede poner en la pantalla de inicio y, en las
 * pantallas que Android permite (tablets con Android 14+ y los teléfonos que ya lo habilitan), también en la de bloqueo.
 * Solo trabaja mientras hay uno colocado, suena algo y el ajuste «Letra en el widget» está activo; cambiar de línea solo manda el texto.
 */
class LyricsWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) = LyricsWidgets.full(context)
}

object LyricsWidgets {
    private var rows: List<LyricRow> = emptyList()
    private var rowsFor = ""
    private var loading = false
    private var cover: Bitmap? = null
    private var coverFor = ""
    private var lastKey = ""                        // canción + línea ya mostradas
    private var idsCache = IntArray(0)
    private var idsAt = 0L

    private fun ids(ctx: Context): IntArray {
        val now = System.currentTimeMillis()
        if (now - idsAt > 4000) {
            idsCache = AppWidgetManager.getInstance(ctx).getAppWidgetIds(ComponentName(ctx, LyricsWidget::class.java)); idsAt = now
        }
        return idsCache
    }

    /** Pide a Android que agregue el widget (donde el sistema lo permite, también a la pantalla de bloqueo). */
    fun pin(ctx: Context) {
        val mgr = AppWidgetManager.getInstance(ctx)
        if (android.os.Build.VERSION.SDK_INT >= 26 && mgr.isRequestPinAppWidgetSupported) mgr.requestPinAppWidget(ComponentName(ctx, LyricsWidget::class.java), null, null)
        else com.bibliotecayt.data.toast("Tu launcher no lo permite desde acá: mantené apretada la pantalla de inicio → Widgets")
    }

    /** ¿Hay que trabajar? (hay uno colocado y el ajuste está activo) */
    fun active(ctx: Context): Boolean = App.settings.lockLyrics && ids(ctx).isNotEmpty()

    private fun sp(ctx: Context) = ctx.applicationContext.getSharedPreferences("widget", Context.MODE_PRIVATE)

    /** Redibuja todo (canción nueva, play/pausa, colocar el widget). */
    fun full(ctx: Context) {
        val c = ctx.applicationContext
        idsAt = 0L
        val ids = ids(c)
        if (ids.isEmpty()) return
        val mgr = AppWidgetManager.getInstance(c)
        mgr.updateAppWidget(ids, build(c, WidgetLyric("", "", -1)))
        val art = sp(c).getString("art", "") ?: ""
        if (art.isNotBlank() && art != coverFor) App.scope.launch {
            val b = runCatching { Covers.load(art)?.let { Bitmap.createScaledBitmap(it, 360, 360, true) } }.getOrNull()
            cover = b; coverFor = art
            AppWidgetManager.getInstance(c).updateAppWidget(ids(c), build(c, WidgetLyric("", "", -1)))
        }
        lastKey = ""
    }

    /** Lo llama el servicio unas veces por segundo mientras suena. Solo envía algo cuando cambia la línea. */
    fun tick(ctx: Context, player: Player) {
        val c = ctx.applicationContext
        if (!active(c)) return
        val vid = player.currentMediaItem?.mediaMetadata?.extras?.getString("vid") ?: player.currentMediaItem?.mediaId?.removePrefix("yt:") ?: return
        if (vid != rowsFor) {
            rowsFor = vid; rows = emptyList()
            if (!loading) {
                loading = true
                App.scope.launch {
                    val r = withContext(Dispatchers.IO) { runCatching { App.db.dao().lyricsOnce(vid) }.getOrNull() }
                    if (rowsFor == vid) rows = r?.let { lyricRows(it.plain, it.synced, true) } ?: emptyList()
                    loading = false
                    full(c)
                }
            }
            return
        }
        val w = com.bibliotecayt.data.widgetLyric(rows, player.currentPosition)
        val key = "$vid#${w.index}"
        if (key == lastKey) return
        lastKey = key
        val rv = RemoteViews(c.packageName, R.layout.widget_lyrics)
        applyLine(rv, w)
        AppWidgetManager.getInstance(c).partiallyUpdateAppWidget(ids(c), rv)
    }

    private fun applyLine(rv: RemoteViews, w: WidgetLyric) {
        val synced = w.index != -1
        rv.setTextViewText(R.id.w_line, if (synced) w.current else "")
        rv.setTextViewText(R.id.w_next_line, if (synced) w.next else "")
        rv.setViewVisibility(R.id.w_line, if (synced) View.VISIBLE else View.GONE)
        rv.setViewVisibility(R.id.w_next_line, if (synced && w.next.isNotBlank()) View.VISIBLE else View.GONE)
    }

    private fun build(c: Context, w: WidgetLyric): RemoteViews {
        val p = sp(c)
        val st = App.settings
        val rv = RemoteViews(c.packageName, R.layout.widget_lyrics)
        val bg = widgetBgColor(st.widgetBg)
        val ink = widgetContentColor(bg)
        rv.setImageViewResource(R.id.w_bg, if (st.widgetCorners == "square") R.drawable.widget_bg_square else R.drawable.widget_bg)
        rv.setInt(R.id.w_bg, "setColorFilter", bg)
        rv.setInt(R.id.w_bg, "setImageAlpha", PlayerWidgets.alphaFor(st.widgetAlpha))
        val title = p.getString("title", "") ?: ""
        rv.setTextViewText(R.id.w_title, title.ifBlank { "Nada sonando" })
        rv.setTextViewText(R.id.w_artist, if (title.isBlank()) "Tocá para abrir Arcadia" else (p.getString("artist", "") ?: ""))
        rv.setTextColor(R.id.w_title, ink); rv.setTextColor(R.id.w_artist, (ink and 0x00FFFFFF) or 0xCC000000.toInt())
        rv.setTextColor(R.id.w_line, ink); rv.setTextColor(R.id.w_next_line, (ink and 0x00FFFFFF) or 0x99000000.toInt())
        applyLine(rv, w)
        rv.setImageViewResource(R.id.w_play, if (p.getBoolean("playing", false)) R.drawable.ic_w_pause else R.drawable.ic_w_play)
        rv.setInt(R.id.w_play, "setColorFilter", ink)
        rv.setOnClickPendingIntent(R.id.w_play, PendingIntent.getBroadcast(c, 1, Intent(c, WidgetReceiver::class.java).setAction(PlayerWidgets.A_TOGGLE),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        val b = cover
        if (b != null && coverFor == (p.getString("art", "") ?: "")) rv.setImageViewBitmap(R.id.w_cover, b) else rv.setImageViewResource(R.id.w_cover, R.drawable.ic_app)
        val open = PendingIntent.getActivity(c, 10, Intent(c, MainActivity::class.java).putExtra("tab", "player")
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        rv.setOnClickPendingIntent(R.id.w_cover, open)
        rv.setOnClickPendingIntent(R.id.w_text, open)
        return rv
    }
}
