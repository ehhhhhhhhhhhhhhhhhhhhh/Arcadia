package com.bibliotecayt.data

import android.net.Uri
import com.bibliotecayt.App
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** Copia de seguridad: ajustes, playlists (con sus canciones de la nube) e historial. No copia los audios. */
object Backup {
    suspend fun export(out: Uri) = withContext(Dispatchers.IO) {
        val d = App.db.dao()
        val root = JSONObject()
        root.put("version", BACKUP_VERSION).put("createdAt", System.currentTimeMillis()).put("app", "Arcadia")
        val st = JSONObject()
        App.settings.sp.all.forEach { (k, v) -> if (backupKeyAllowed(k) && (v is Boolean || v is Int || v is String)) st.put(k, v) }
        root.put("settings", st)
        val songs = d.songsOnce().groupBy { it.playlistId }
        val pls = JSONArray()
        d.playlistsOnce().forEach { pl ->
            val arr = JSONArray()
            (songs[pl.id] ?: emptyList()).sortedBy { it.pos }.forEach {
                arr.put(JSONObject().put("id", it.videoId).put("t", it.title).put("a", it.artist)
                    .put("al", it.album ?: "").put("th", it.thumb ?: "").put("d", it.durationSec).put("ad", it.addedAt))
            }
            pls.put(JSONObject().put("name", pl.name).put("fav", pl.id == FAV_ID).put("songs", arr))
        }
        root.put("playlists", pls)
        val pl = JSONArray()
        d.playedOnce().forEach { pl.put(JSONObject().put("id", it.videoId).put("t", it.title).put("a", it.artist).put("n", it.plays)) }
        root.put("played", pl)
        val ly = JSONArray()
        d.lyricsAll().forEach { ly.put(JSONObject().put("id", it.videoId).put("p", it.plain).put("s", it.synced ?: "").put("e", it.edited)) }
        root.put("lyrics", ly)
        val dl = JSONArray()
        d.dislikesOnce().forEach { dl.put(JSONObject().put("ref", it.ref).put("kind", it.kind).put("label", it.label)) }
        root.put("dislikes", dl)
        val lg = JSONArray()
        d.logAll().forEach { lg.put(JSONObject().put("id", it.videoId).put("t", it.title).put("a", it.artist).put("al", it.album ?: "").put("th", it.thumb ?: "").put("d", it.durationSec).put("at", it.playedAt)) }
        root.put("log", lg)
        val fw = JSONArray()
        d.followedOnce().forEach { fw.put(JSONObject().put("ref", it.ref).put("name", it.name).put("b", it.browseId ?: "").put("th", it.thumb ?: "").put("at", it.followedAt)) }
        root.put("followed", fw)
        val fa = JSONArray()
        d.favAlbumsOnce().forEach { fa.put(JSONObject().put("ref", it.ref).put("name", it.name).put("a", it.artist).put("th", it.thumb ?: "").put("at", it.addedAt)) }
        root.put("albums", fa)
        App.instance.contentResolver.openOutputStream(out, "wt")!!.use { it.write(root.toString().toByteArray()) }
    }

    suspend fun restore(src: Uri): String = withContext(Dispatchers.IO) {
        val txt = App.instance.contentResolver.openInputStream(src)!!.bufferedReader().use { it.readText() }
        val root = JSONObject(txt)
        val any = listOf("playlists", "played", "lyrics", "dislikes", "log", "followed", "albums", "settings").any { root.has(it) }
        backupProblem(root.optInt("version", 1), any)?.let { error(it) }      // se revisa ANTES de tocar nada
        val d = App.db.dao()
        var imported = 0
        // Una copia corrupta o editada puede fallar a mitad de la importación: todas las escrituras de Room deben revertirse juntas.
        App.db.withTransaction {
            val existing = d.playlistsOnce().associateBy { it.name }
            root.optJSONArray("playlists")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val name = o.getString("name")
                    val pid = if (o.optBoolean("fav")) FAV_ID else existing[name]?.id ?: Playlists.create(name).also { imported++ }
                    val sa = o.optJSONArray("songs") ?: continue
                    val list = (0 until sa.length()).map { k ->
                        val s = sa.getJSONObject(k)
                        PlaylistSong(pid, s.getString("id"), s.getString("t"), s.getString("a"), s.optString("al").ifBlank { null },
                            s.optString("th").ifBlank { null }, s.optLong("d"), 0, s.optLong("ad", 0L))
                    }
                    Playlists.addSongs(pid, list)
                }
            }
            root.optJSONArray("played")?.let { a ->
                for (i in 0 until a.length()) {
                    val o = a.getJSONObject(i)
                    d.insertPlayed(Played(o.getString("id"), o.getString("t"), o.getString("a"), null, o.optInt("n", 1), System.currentTimeMillis()))
                }
            }
            root.optJSONArray("lyrics")?.let { a ->
                for (i in 0 until a.length()) {
                    val o = a.getJSONObject(i)
                    d.putLyrics(LyricsRow(o.getString("id"), o.getString("p"), o.optString("s").ifBlank { null }, o.optBoolean("e"), System.currentTimeMillis()))
                }
            }
            root.optJSONArray("dislikes")?.let { a ->
                for (i in 0 until a.length()) {
                    val o = a.getJSONObject(i)
                    d.putDislike(Dislike(o.getString("ref"), o.getString("kind"), o.optString("label"), System.currentTimeMillis()))
                }
            }
            root.optJSONArray("log")?.let { a ->
                val have = d.logAll().map { it.videoId + "|" + it.playedAt }.toHashSet()
                for (i in 0 until a.length()) {
                    val o = a.getJSONObject(i)
                    if ((o.getString("id") + "|" + o.getLong("at")) in have) continue
                    d.insertLog(PlayLog(0, o.getString("id"), o.getString("t"), o.getString("a"), o.optString("al").ifBlank { null },
                        o.optString("th").ifBlank { null }, o.optLong("d"), o.getLong("at")))
                }
            }
        }
        root.optJSONArray("followed")?.let { a ->
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                d.putFollowed(FollowedArtist(o.getString("ref"), o.getString("name"), o.optString("b").ifBlank { null }, o.optString("th").ifBlank { null }, o.optLong("at")))
            }
        }
        root.optJSONArray("albums")?.let { a ->
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                d.putFavAlbum(FavAlbum(o.getString("ref"), o.getString("name"), o.optString("a"), o.optString("th").ifBlank { null }, o.optLong("at")))
            }
        }
        root.optJSONObject("settings")?.let { st ->
            val e = App.settings.sp.edit()
            for (k in st.keys()) {
                if (!backupKeyAllowed(k)) continue
                when (val v = st.get(k)) {
                    is Boolean -> e.putBoolean(k, v)
                    is Int -> e.putInt(k, v)
                    is String -> e.putString(k, v)
                }
            }
            e.apply()
        }
        "Listo: $imported listas nuevas. Reiniciá la app para aplicar los ajustes."
    }
}
