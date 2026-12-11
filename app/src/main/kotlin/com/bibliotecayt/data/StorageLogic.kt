package com.bibliotecayt.data

/* Limpieza de espacio (parte pura, probada en la JVM). Solo decide qué archivos "sobran"; el borrado lo confirma el usuario. */

data class FileEntry(val path: String, val size: Long)

/** Archivos que ninguna canción de la biblioteca usa. [referenced] = rutas en uso. */
fun findOrphans(files: List<FileEntry>, referenced: Set<String>): List<FileEntry> = files.filter { it.path !in referenced }

val MEDIA_EXTENSIONS = setOf("mp3", "m4a", "opus", "ogg", "aac", "mp4", "mkv", "webm", "flac", "wav")

fun isMediaFile(name: String): Boolean = name.substringAfterLast('.', "").lowercase() in MEDIA_EXTENSIONS

fun totalSize(files: List<FileEntry>): Long = files.sumOf { it.size }
