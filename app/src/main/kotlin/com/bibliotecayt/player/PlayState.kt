package com.bibliotecayt.player

import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import com.bibliotecayt.App
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Recuerda al cerrar la app: la cola, en qué canción y en qué segundo ibas, si estaba en bucle y si estaba el aleatorio.
 * La cola vive en un archivo; lo chico (posición, repetir, aleatorio) en SharedPreferences.
 */
object PlayState {
    private val prefs get() = App.instance.getSharedPreferences("playstate", Context.MODE_PRIVATE)
    private val file get() = File(App.instance.filesDir, "queue.json")

    data class Restored(val items: List<MediaItem>, val index: Int, val posMs: Long, val repeat: Int)

    fun saveQueue(p: Player) {
        runCatching {
            val n = p.mediaItemCount
            val arr = JSONArray()
            for (i in 0 until n) {
                val m = p.getMediaItemAt(i)
                val md = m.mediaMetadata
                arr.put(JSONObject()
                    .put("id", m.mediaId).put("uri", m.localConfiguration?.uri?.toString() ?: "")
                    .put("t", md.title?.toString() ?: "").put("a", md.artist?.toString() ?: "")
                    .put("al", md.albumTitle?.toString() ?: "").put("art", md.artworkUri?.toString() ?: "")
                    .put("vid", md.extras?.getString("vid") ?: ""))
            }
            file.writeText(arr.toString())
            savePosition(p)
        }
    }

    fun savePosition(p: Player) {
        runCatching {
            prefs.edit().putInt("index", p.currentMediaItemIndex).putLong("pos", p.currentPosition.coerceAtLeast(0L))
                .putInt("repeat", p.repeatMode).apply()
        }
    }

    fun saveShuffle(on: Boolean, order: List<String>) {
        runCatching { prefs.edit().putBoolean("shuffle", on).putString("order", JSONArray(order).toString()).apply() }
    }

    val shuffle: Boolean get() = prefs.getBoolean("shuffle", false)
    val order: List<String> get() = runCatching {
        val a = JSONArray(prefs.getString("order", "[]") ?: "[]")
        (0 until a.length()).map { a.getString(it) }
    }.getOrDefault(emptyList())

    fun restore(): Restored? = runCatching {
        if (!App.settings.resumePlayback || !file.exists()) return null
        val arr = JSONArray(file.readText())
        if (arr.length() == 0) return null
        val items = (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            val extras = Bundle().apply { putString("vid", o.optString("vid")) }
            MediaItem.Builder().setMediaId(o.getString("id")).setUri(o.getString("uri"))
                .setMediaMetadata(
                    MediaMetadata.Builder().setTitle(o.optString("t")).setArtist(o.optString("a"))
                        .setAlbumTitle(o.optString("al").ifBlank { null })
                        .setArtworkUri(o.optString("art").takeIf { it.isNotBlank() }?.let { Uri.parse(it) })
                        .setExtras(extras).build()
                ).build()
        }
        Restored(items, prefs.getInt("index", 0).coerceIn(0, items.lastIndex), prefs.getLong("pos", 0L), prefs.getInt("repeat", Player.REPEAT_MODE_OFF))
    }.getOrNull()

    fun clear() { runCatching { file.delete(); prefs.edit().clear().apply() } }
}
