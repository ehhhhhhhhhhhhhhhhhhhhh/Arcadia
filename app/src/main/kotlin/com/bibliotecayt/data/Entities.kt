package com.bibliotecayt.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** Lista fija "Favoritas" (los ♥). */
const val FAV_ID = -1L

@Entity(tableName = "tracks")
data class Track(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val videoId: String,
    val title: String,
    val artist: String,
    val filePath: String,
    val isVideo: Boolean,
    val durationSec: Long,
    val thumbPath: String?,
    val quality: String,
    val sizeBytes: Long,
    val sourceUrl: String,
    val addedAt: Long = System.currentTimeMillis(),
    val favorite: Boolean = false,
    val album: String? = null,
    @ColumnInfo(defaultValue = "0") val year: Int = 0,
    val label: String? = null,
    val genre: String? = null,
    @ColumnInfo(defaultValue = "0") val trackNo: Int = 0,
    @ColumnInfo(defaultValue = "0") val discNo: Int = 0,
    val thumbOrig: String? = null          // portada original (para "recuperar la portada anterior")
)

@Entity(tableName = "playlists")
data class Playlist(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long = System.currentTimeMillis(),
    @ColumnInfo(defaultValue = "0") val sortPos: Long = 0
)

/** Una canción dentro de una lista: puede estar descargada o solo en la nube. */
@Entity(tableName = "playlist_songs", primaryKeys = ["playlistId", "videoId"])
data class PlaylistSong(
    val playlistId: Long,
    val videoId: String,
    val title: String,
    val artist: String,
    val album: String?,
    val thumb: String?,
    val durationSec: Long,
    val pos: Long,
    @ColumnInfo(defaultValue = "0") val addedAt: Long = 0L
)

/** Resumen por canción: cantidad de reproducciones y última vez. */
@Entity(tableName = "played")
data class Played(
    @PrimaryKey val videoId: String,
    val title: String,
    val artist: String,
    val thumb: String?,
    val plays: Int,
    val lastAt: Long,
    val album: String? = null,
    @ColumnInfo(defaultValue = "0") val durationSec: Long = 0L
)

/** Una fila por cada reproducción contada (para "esta semana / este mes" y el resumen compartible). */
@Entity(tableName = "play_log", indices = [Index("videoId"), Index("playedAt")])
data class PlayLog(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val videoId: String,
    val title: String,
    val artist: String,
    val album: String?,
    val thumb: String?,
    val durationSec: Long,
    val playedAt: Long
)

@Entity(tableName = "search_terms")
data class SearchTerm(@PrimaryKey val term: String, val hits: Int, val lastAt: Long)

/** Letra de una canción. Solo existe si el usuario tocó el botón de letra (o la escribió él). */
@Entity(tableName = "lyrics")
data class LyricsRow(
    @PrimaryKey val videoId: String,
    val plain: String,
    val synced: String?,
    val edited: Boolean,
    val updatedAt: Long
)

/** "No me gusta" / "No recomendar". kind = "song" (ref = videoId) o "artist" (ref = artista normalizado). */
@Entity(tableName = "dislikes")
data class Dislike(
    @PrimaryKey val ref: String,
    val kind: String,
    val label: String,
    val createdAt: Long
)


// =====================================================================================
//  Arcadia (base de datos v6)
// =====================================================================================

/** Perfil de artista ya descargado (foto, biografía y discografía en JSON) para no volver a pedirlo a internet. */
@Entity(tableName = "artist_cache")
data class ArtistCache(
    @PrimaryKey val ref: String,            // nombre normalizado
    val name: String,
    val browseId: String?,
    val thumb: String?,
    val bio: String?,
    val json: String,
    val updatedAt: Long
)

@Entity(tableName = "followed_artists")
data class FollowedArtist(
    @PrimaryKey val ref: String,
    val name: String,
    val browseId: String?,
    val thumb: String?,
    val followedAt: Long
)

/** Lista de canciones de un álbum (orden real) ya consultada. ref = artista normalizado + \u0001 + álbum normalizado. */
@Entity(tableName = "album_cache")
data class AlbumCache(
    @PrimaryKey val ref: String,
    val browseId: String,
    val name: String,
    val artist: String,
    val year: Int,
    val released: String?,
    val thumb: String?,
    val json: String,
    val updatedAt: Long
)

@Entity(tableName = "fav_albums")
data class FavAlbum(
    @PrimaryKey val ref: String,
    val name: String,
    val artist: String,
    val thumb: String?,
    val addedAt: Long
)

/** Datos técnicos y estado de validación de un archivo. Se vuelven a leer solo si cambia el tamaño o la fecha. */
@Entity(tableName = "file_info")
data class FileInfoRow(
    @PrimaryKey val trackId: Long,
    val sizeBytes: Long,
    val modifiedAt: Long,
    val json: String,
    val real: Boolean,                      // true = leído del archivo; false = estimado
    val status: String,                     // ok | warn | bad
    val checkedAt: Long
)

/** Cada vez que una canción empieza a sonar. playedMs = lo que realmente se escuchó; counted = pasó el umbral. */
@Entity(tableName = "play_events", indices = [Index("startedAt"), Index("videoId")])
data class PlayEvent(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val videoId: String,
    val title: String,
    val artist: String,
    val album: String?,
    val startedAt: Long,
    val playedMs: Long,
    val durationMs: Long,
    val counted: Boolean,
    val isRepeat: Boolean
)

/** Canciones que vinieron de otro lado (Spotify, una carpeta). */
@Entity(tableName = "import_marks")
data class ImportMark(
    @PrimaryKey val videoId: String,
    val source: String,
    val at: Long
)

/** Vínculo "clave de biblioteca → edición de YouTube Music" (columnas de album_cache). No es una tabla: solo el resultado de una consulta. */
data class AlbumLink(val ref: String, val browseId: String)

/** Resultado de consulta (no es tabla): foto real guardada de un artista. */
data class ArtistThumb(val ref: String, val thumb: String?)
