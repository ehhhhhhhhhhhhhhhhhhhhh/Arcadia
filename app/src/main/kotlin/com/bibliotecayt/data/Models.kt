package com.bibliotecayt.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Dao
interface TrackDao {
    // ---- canciones y videos descargados ----
    @Query("SELECT * FROM tracks WHERE isVideo = 0") fun music(): Flow<List<Track>>
    @Query("SELECT * FROM tracks WHERE isVideo = 1 ORDER BY addedAt DESC") fun videos(): Flow<List<Track>>
    @Query("SELECT videoId FROM tracks WHERE isVideo = 0") fun savedIds(): Flow<List<String>>
    @Insert suspend fun insert(t: Track): Long
    @Delete suspend fun delete(t: Track)
    @Query("SELECT COALESCE(SUM(sizeBytes), 0) FROM tracks") suspend fun totalSize(): Long
    @Query("UPDATE tracks SET title = :t, artist = :a, album = :al WHERE id = :id") suspend fun updateMeta(id: Long, t: String, a: String, al: String?)
    @Query("UPDATE tracks SET title = :t, artist = :a, album = :al, year = :y, genre = :g, trackNo = :n, label = :l WHERE id = :id")
    suspend fun updateFull(id: Long, t: String, a: String, al: String?, y: Int, g: String?, n: Int, l: String?)
    @Query("UPDATE tracks SET album = :al, year = :y, genre = :g, trackNo = :n, label = :l WHERE id = :id")
    suspend fun fillMeta(id: Long, al: String?, y: Int, g: String?, n: Int, l: String?)
    @Query("UPDATE tracks SET thumbPath = :p WHERE id = :id") suspend fun setThumb(id: Long, p: String?)
    @Query("UPDATE tracks SET album = :newAlbum, artist = :newArtist WHERE artist = :oldArtist AND COALESCE(album, '') = :oldAlbum AND isVideo = 0")
    suspend fun renameAlbum(oldArtist: String, oldAlbum: String, newArtist: String, newAlbum: String?)
    @Query("SELECT COUNT(*) FROM tracks WHERE thumbPath = :p") suspend fun countThumb(p: String): Int
    @Query("SELECT COUNT(*) FROM tracks WHERE thumbOrig = :p") suspend fun countThumbOrig(p: String): Int
    @Query("SELECT * FROM tracks") suspend fun allTracksOnce(): List<Track>
    @Query("SELECT * FROM tracks WHERE isVideo = 0") suspend fun musicOnce(): List<Track>
    @Query("SELECT * FROM tracks WHERE id = :id") suspend fun trackById(id: Long): Track?
    @Query("SELECT * FROM tracks WHERE videoId = :vid AND isVideo = 0 LIMIT 1") suspend fun trackByVid(vid: String): Track?
    @Query("SELECT COUNT(*) FROM tracks WHERE filePath = :p") suspend fun countPath(p: String): Int
    @Query("UPDATE tracks SET filePath = :p WHERE id = :id") suspend fun setPath(id: Long, p: String)
    @Query("UPDATE tracks SET thumbPath = :p, thumbOrig = COALESCE(thumbOrig, thumbPath) WHERE id = :id") suspend fun setThumbKeepOrig(id: Long, p: String?)
    @Query("UPDATE tracks SET thumbPath = thumbOrig, thumbOrig = NULL WHERE id = :id AND thumbOrig IS NOT NULL") suspend fun restoreThumb(id: Long)
    @Query("UPDATE tracks SET album = :al, year = :y, genre = :g, trackNo = :n, label = :l, discNo = :d WHERE id = :id")
    suspend fun fillMeta2(id: Long, al: String?, y: Int, g: String?, n: Int, l: String?, d: Int)
    @Query("UPDATE tracks SET trackNo = :n, discNo = :d WHERE id = :id") suspend fun setOrderNo(id: Long, n: Int, d: Int)
    @Query("UPDATE tracks SET year = :y WHERE id = :id") suspend fun setYear(id: Long, y: Int)

    // ---- listas de reproducción ----
    // id -100 = lista interna y oculta de canciones sin archivo (KEPT_ID): no se muestra entre las listas del usuario
    @Query("SELECT * FROM playlists WHERE id != -100 ORDER BY sortPos ASC, createdAt DESC") fun playlists(): Flow<List<Playlist>>
    @Query("SELECT COUNT(*) FROM playlist_songs WHERE videoId = :vid") suspend fun listCountOf(vid: String): Int
    @Insert suspend fun insertPlaylist(p: Playlist): Long
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertPlaylistIgnore(p: Playlist): Long
    @Query("UPDATE playlists SET name = :name WHERE id = :id") suspend fun renamePlaylist(id: Long, name: String)
    @Query("UPDATE playlists SET sortPos = :pos WHERE id = :id") suspend fun setPlaylistPos(id: Long, pos: Long)
    @Query("DELETE FROM playlists WHERE id = :id") suspend fun deletePlaylist(id: Long)
    @Query("SELECT * FROM playlists") suspend fun playlistsOnce(): List<Playlist>

    @Query("SELECT * FROM playlist_songs ORDER BY pos ASC") fun allSongs(): Flow<List<PlaylistSong>>
    @Query("SELECT * FROM playlist_songs") suspend fun songsOnce(): List<PlaylistSong>
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun addSong(s: PlaylistSong)
    @Query("DELETE FROM playlist_songs WHERE playlistId = :pid AND videoId = :vid") suspend fun removeSong(pid: Long, vid: String)
    @Query("DELETE FROM playlist_songs WHERE playlistId = :pid AND videoId IN (:vids)") suspend fun removeSongs(pid: Long, vids: List<String>)
    @Query("DELETE FROM playlist_songs WHERE videoId IN (:vids)") suspend fun removeSongsEverywhere(vids: List<String>)
    @Query("DELETE FROM playlist_songs WHERE playlistId = :pid") suspend fun clearPlaylist(pid: Long)
    @Query("UPDATE playlist_songs SET pos = :pos WHERE playlistId = :pid AND videoId = :vid") suspend fun setSongPos(pid: Long, vid: String, pos: Long)
    @Query("SELECT MAX(pos) FROM playlist_songs WHERE playlistId = :pid") suspend fun maxPos(pid: Long): Long?
    @Query("UPDATE playlist_songs SET title = :t, artist = :a, album = :al WHERE videoId = :vid")
    suspend fun mirrorSongMeta(vid: String, t: String, a: String, al: String?)
    @Query("UPDATE playlist_songs SET thumb = :th WHERE videoId = :vid") suspend fun mirrorSongThumb(vid: String, th: String?)

    // ---- historial ----
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertPlayed(p: Played)
    @Query("UPDATE played SET plays = plays + 1, lastAt = :now WHERE videoId = :id") suspend fun bumpPlayed(id: String, now: Long)
    @Query("UPDATE played SET album = :al, durationSec = :d WHERE videoId = :id AND (:d > 0)") suspend fun touchPlayedInfo(id: String, al: String?, d: Long)
    @Query("UPDATE played SET lastAt = :now WHERE videoId = :id") suspend fun touchLast(id: String, now: Long)
    @Query("SELECT * FROM played ORDER BY lastAt DESC LIMIT 15") fun recentPlayed(): Flow<List<Played>>
    @Query("SELECT * FROM played") fun playedAll(): Flow<List<Played>>
    @Query("SELECT * FROM played ORDER BY plays DESC, lastAt DESC LIMIT :n") suspend fun topPlayed(n: Int): List<Played>
    @Query("SELECT * FROM played") suspend fun playedOnce(): List<Played>
    @Query("DELETE FROM played") suspend fun clearPlayed()
    @Query("DELETE FROM played WHERE videoId IN (:vids)") suspend fun deletePlayed(vids: List<String>)

    @Insert suspend fun insertLog(l: PlayLog)
    @Query("SELECT * FROM play_log WHERE playedAt >= :since ORDER BY playedAt DESC") suspend fun logSince(since: Long): List<PlayLog>
    @Query("SELECT * FROM play_log ORDER BY playedAt DESC") suspend fun logAll(): List<PlayLog>
    @Query("SELECT * FROM play_log WHERE playedAt >= :from AND playedAt < :to ORDER BY playedAt DESC") suspend fun logBetween(from: Long, to: Long): List<PlayLog>
    @Query("DELETE FROM play_log") suspend fun clearLog()
    @Query("DELETE FROM play_log WHERE videoId IN (:vids)") suspend fun deleteLog(vids: List<String>)

    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertTerm(t: SearchTerm)
    @Query("UPDATE search_terms SET hits = hits + 1, lastAt = :now WHERE term = :term") suspend fun bumpTerm(term: String, now: Long)
    @Query("SELECT * FROM search_terms ORDER BY lastAt DESC LIMIT 12") fun recentTerms(): Flow<List<SearchTerm>>
    @Query("SELECT * FROM search_terms ORDER BY lastAt DESC LIMIT :n") suspend fun recentTermsList(n: Int): List<SearchTerm>
    @Query("DELETE FROM search_terms") suspend fun clearTerms()

    // ---- letras ----
    @Query("SELECT * FROM lyrics WHERE videoId = :vid") fun lyricsFlow(vid: String): Flow<LyricsRow?>
    @Query("SELECT * FROM lyrics WHERE videoId = :vid") suspend fun lyricsOnce(vid: String): LyricsRow?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putLyrics(l: LyricsRow)
    @Query("DELETE FROM lyrics WHERE videoId = :vid") suspend fun deleteLyrics(vid: String)
    @Query("SELECT videoId FROM lyrics") suspend fun lyricsIds(): List<String>
    @Query("SELECT * FROM lyrics") suspend fun lyricsAll(): List<LyricsRow>

    // ---- artistas (caché y seguidos) ----
    @Query("SELECT * FROM artist_cache WHERE ref = :ref") suspend fun artistCache(ref: String): ArtistCache?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putArtistCache(a: ArtistCache)
    @Query("DELETE FROM artist_cache") suspend fun clearArtistCache()
    @Query("SELECT * FROM followed_artists ORDER BY followedAt DESC") fun followedFlow(): Flow<List<FollowedArtist>>
    @Query("SELECT * FROM followed_artists") suspend fun followedOnce(): List<FollowedArtist>
    @Query("SELECT ref, thumb FROM artist_cache WHERE thumb IS NOT NULL AND thumb != ''") suspend fun artistThumbs(): List<ArtistThumb>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putFollowed(a: FollowedArtist)
    @Query("DELETE FROM followed_artists WHERE ref = :ref") suspend fun unfollow(ref: String)

    // ---- álbumes (caché y favoritos) ----
    @Query("SELECT * FROM album_cache WHERE ref = :ref") suspend fun albumCache(ref: String): AlbumCache?
    @Query("SELECT * FROM album_cache WHERE browseId = :id LIMIT 1") suspend fun albumCacheById(id: String): AlbumCache?
    @Query("SELECT * FROM album_cache") suspend fun albumCacheAll(): List<AlbumCache>
    @Query("SELECT ref, browseId FROM album_cache") fun albumLinksFlow(): Flow<List<AlbumLink>>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putAlbumCache(a: AlbumCache)
    /** Actualiza todas las copias de un álbum (la propia y los vínculos con el nombre de tu biblioteca). */
    @Query("UPDATE album_cache SET year = :year, thumb = :thumb, json = :json, updatedAt = :t WHERE browseId = :id")
    suspend fun refreshAlbumCache(id: String, year: Int, thumb: String?, json: String, t: Long)
    @Query("DELETE FROM album_cache") suspend fun clearAlbumCache()
    @Query("SELECT * FROM fav_albums ORDER BY addedAt DESC") fun favAlbumsFlow(): Flow<List<FavAlbum>>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putFavAlbum(a: FavAlbum)
    @Query("DELETE FROM fav_albums WHERE ref = :ref") suspend fun removeFavAlbum(ref: String)
    @Query("SELECT * FROM fav_albums") suspend fun favAlbumsOnce(): List<FavAlbum>

    // ---- información de archivos ----
    @Query("SELECT * FROM file_info WHERE trackId = :id") suspend fun fileInfo(id: Long): FileInfoRow?
    @Query("SELECT * FROM file_info") suspend fun fileInfoAll(): List<FileInfoRow>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putFileInfo(r: FileInfoRow)
    @Query("DELETE FROM file_info WHERE trackId = :id") suspend fun deleteFileInfo(id: Long)

    // ---- reproducciones reales (Froom) ----
    @Insert suspend fun insertEvent(e: PlayEvent): Long
    @Query("UPDATE play_events SET playedMs = :ms, counted = :c WHERE id = :id") suspend fun updateEvent(id: Long, ms: Long, c: Boolean)
    @Query("SELECT * FROM play_events WHERE startedAt >= :from AND startedAt < :to ORDER BY startedAt ASC") suspend fun eventsBetween(from: Long, to: Long): List<PlayEvent>
    @Query("SELECT * FROM play_events ORDER BY startedAt ASC") suspend fun eventsAll(): List<PlayEvent>
    @Query("SELECT MIN(startedAt) FROM play_events") suspend fun firstEventAt(): Long?
    @Query("SELECT COUNT(*) FROM play_events") suspend fun eventCount(): Int
    @Query("DELETE FROM play_events") suspend fun clearEvents()
    @Query("DELETE FROM play_events WHERE videoId IN (:vids)") suspend fun deleteEvents(vids: List<String>)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun putEventIgnore(e: PlayEvent): Long

    // ---- marcas de importadas ----
    @Query("SELECT * FROM import_marks") fun marksFlow(): Flow<List<ImportMark>>
    @Query("SELECT * FROM import_marks") suspend fun marksOnce(): List<ImportMark>
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun putMark(m: ImportMark)
    @Query("DELETE FROM import_marks WHERE videoId IN (:vids)") suspend fun deleteMarks(vids: List<String>)

    // ---- "no recomendar" ----
    @Query("SELECT * FROM dislikes ORDER BY createdAt DESC") fun dislikesFlow(): Flow<List<Dislike>>
    @Query("SELECT * FROM dislikes") suspend fun dislikesOnce(): List<Dislike>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putDislike(d: Dislike)
    @Query("DELETE FROM dislikes WHERE ref = :ref") suspend fun removeDislike(ref: String)
}

@Database(
    entities = [Track::class, Playlist::class, PlaylistSong::class, Played::class, PlayLog::class,
        SearchTerm::class, LyricsRow::class, Dislike::class,
        ArtistCache::class, FollowedArtist::class, AlbumCache::class, FavAlbum::class, FileInfoRow::class,
        PlayEvent::class, ImportMark::class],
    version = 6, exportSchema = false
)
abstract class AppDb : RoomDatabase() {
    abstract fun dao(): TrackDao

    companion object {
        fun build(ctx: Context): AppDb =
            Room.databaseBuilder(ctx, AppDb::class.java, "library.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6).build()
    }
}

private val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE tracks ADD COLUMN album TEXT")
    }
}

private val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS playlists (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL, createdAt INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS playlist_items (playlistId INTEGER NOT NULL, trackId INTEGER NOT NULL, addedAt INTEGER NOT NULL, PRIMARY KEY(playlistId, trackId))")
        db.execSQL("CREATE TABLE IF NOT EXISTS played (videoId TEXT NOT NULL, title TEXT NOT NULL, artist TEXT NOT NULL, thumb TEXT, plays INTEGER NOT NULL, lastAt INTEGER NOT NULL, PRIMARY KEY(videoId))")
        db.execSQL("CREATE TABLE IF NOT EXISTS search_terms (term TEXT NOT NULL, hits INTEGER NOT NULL, lastAt INTEGER NOT NULL, PRIMARY KEY(term))")
    }
}

/** Listas con canciones de la nube + orden de listas + lista "Favoritas". Conserva lo que ya tenías. */
private val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE playlists ADD COLUMN sortPos INTEGER NOT NULL DEFAULT 0")
        db.execSQL("CREATE TABLE IF NOT EXISTS playlist_songs (playlistId INTEGER NOT NULL, videoId TEXT NOT NULL, title TEXT NOT NULL, artist TEXT NOT NULL, album TEXT, thumb TEXT, durationSec INTEGER NOT NULL, pos INTEGER NOT NULL, PRIMARY KEY(playlistId, videoId))")
        db.execSQL("INSERT OR IGNORE INTO playlist_songs (playlistId, videoId, title, artist, album, thumb, durationSec, pos) " +
            "SELECT pi.playlistId, t.videoId, t.title, t.artist, t.album, CASE WHEN t.thumbPath IS NULL THEN NULL ELSE 'file://' || t.thumbPath END, t.durationSec, pi.addedAt " +
            "FROM playlist_items pi JOIN tracks t ON t.id = pi.trackId WHERE t.videoId != ''")
        db.execSQL("INSERT OR IGNORE INTO playlists (id, name, createdAt, sortPos) VALUES (-1, 'Favoritas', 0, -1)")
        db.execSQL("INSERT OR IGNORE INTO playlist_songs (playlistId, videoId, title, artist, album, thumb, durationSec, pos) " +
            "SELECT -1, videoId, title, artist, album, CASE WHEN thumbPath IS NULL THEN NULL ELSE 'file://' || thumbPath END, durationSec, addedAt " +
            "FROM tracks WHERE favorite = 1 AND videoId != '' AND isVideo = 0")
    }
}

/**
 * v5: año/sello/género/n.º de pista, fecha en que se agregó cada canción a una lista, registro de cada reproducción
 * (semana / mes / resumen), letras y "no recomendar". No se pierde nada de lo que ya tenías.
 */
private val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE tracks ADD COLUMN year INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE tracks ADD COLUMN label TEXT")
        db.execSQL("ALTER TABLE tracks ADD COLUMN genre TEXT")
        db.execSQL("ALTER TABLE tracks ADD COLUMN trackNo INTEGER NOT NULL DEFAULT 0")

        db.execSQL("ALTER TABLE playlist_songs ADD COLUMN addedAt INTEGER NOT NULL DEFAULT 0")
        // En la v4 la columna "pos" de lo migrado guardaba la fecha en que se agregó
        db.execSQL("UPDATE playlist_songs SET addedAt = pos WHERE pos > 1000000000000")

        db.execSQL("ALTER TABLE played ADD COLUMN album TEXT")
        db.execSQL("ALTER TABLE played ADD COLUMN durationSec INTEGER NOT NULL DEFAULT 0")
        db.execSQL("UPDATE played SET durationSec = COALESCE((SELECT t.durationSec FROM tracks t WHERE t.videoId = played.videoId LIMIT 1), 0)")
        db.execSQL("UPDATE played SET album = (SELECT t.album FROM tracks t WHERE t.videoId = played.videoId LIMIT 1)")

        db.execSQL("CREATE TABLE IF NOT EXISTS play_log (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, videoId TEXT NOT NULL, title TEXT NOT NULL, artist TEXT NOT NULL, album TEXT, thumb TEXT, durationSec INTEGER NOT NULL, playedAt INTEGER NOT NULL)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_play_log_videoId ON play_log (videoId)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_play_log_playedAt ON play_log (playedAt)")

        db.execSQL("CREATE TABLE IF NOT EXISTS lyrics (videoId TEXT NOT NULL, plain TEXT NOT NULL, synced TEXT, edited INTEGER NOT NULL, updatedAt INTEGER NOT NULL, PRIMARY KEY(videoId))")
        db.execSQL("CREATE TABLE IF NOT EXISTS dislikes (ref TEXT NOT NULL, kind TEXT NOT NULL, label TEXT NOT NULL, createdAt INTEGER NOT NULL, PRIMARY KEY(ref))")
    }
}

/**
 * v6 (Arcadia): n.º de disco, portada original, caché de artistas y álbumes, artistas seguidos, álbumes favoritos,
 * datos técnicos de archivos, reproducciones reales y marcas de importadas. Solo agrega: no toca lo que ya tenías.
 */
val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE tracks ADD COLUMN discNo INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE tracks ADD COLUMN thumbOrig TEXT")
        db.execSQL("CREATE TABLE IF NOT EXISTS artist_cache (ref TEXT NOT NULL, name TEXT NOT NULL, browseId TEXT, thumb TEXT, bio TEXT, json TEXT NOT NULL, updatedAt INTEGER NOT NULL, PRIMARY KEY(ref))")
        db.execSQL("CREATE TABLE IF NOT EXISTS followed_artists (ref TEXT NOT NULL, name TEXT NOT NULL, browseId TEXT, thumb TEXT, followedAt INTEGER NOT NULL, PRIMARY KEY(ref))")
        db.execSQL("CREATE TABLE IF NOT EXISTS album_cache (ref TEXT NOT NULL, browseId TEXT NOT NULL, name TEXT NOT NULL, artist TEXT NOT NULL, year INTEGER NOT NULL, released TEXT, thumb TEXT, json TEXT NOT NULL, updatedAt INTEGER NOT NULL, PRIMARY KEY(ref))")
        db.execSQL("CREATE TABLE IF NOT EXISTS fav_albums (ref TEXT NOT NULL, name TEXT NOT NULL, artist TEXT NOT NULL, thumb TEXT, addedAt INTEGER NOT NULL, PRIMARY KEY(ref))")
        db.execSQL("CREATE TABLE IF NOT EXISTS file_info (trackId INTEGER NOT NULL, sizeBytes INTEGER NOT NULL, modifiedAt INTEGER NOT NULL, json TEXT NOT NULL, real INTEGER NOT NULL, status TEXT NOT NULL, checkedAt INTEGER NOT NULL, PRIMARY KEY(trackId))")
        db.execSQL("CREATE TABLE IF NOT EXISTS play_events (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, videoId TEXT NOT NULL, title TEXT NOT NULL, artist TEXT NOT NULL, album TEXT, startedAt INTEGER NOT NULL, playedMs INTEGER NOT NULL, durationMs INTEGER NOT NULL, counted INTEGER NOT NULL, isRepeat INTEGER NOT NULL)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_play_events_startedAt ON play_events (startedAt)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_play_events_videoId ON play_events (videoId)")
        db.execSQL("CREATE TABLE IF NOT EXISTS import_marks (videoId TEXT NOT NULL, source TEXT NOT NULL, at INTEGER NOT NULL, PRIMARY KEY(videoId))")
        // Las canciones que se agregaron desde una carpeta (sin enlace de origen) quedan marcadas como importadas
        db.execSQL("INSERT OR IGNORE INTO import_marks (videoId, source, at) SELECT CASE WHEN videoId = '' THEN 'trk_' || id ELSE videoId END, 'file', addedAt FROM tracks WHERE isVideo = 0 AND sourceUrl = ''")
    }
}
