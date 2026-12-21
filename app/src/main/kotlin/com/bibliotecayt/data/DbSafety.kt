package com.bibliotecayt.data

import android.content.Context
import android.os.StatFs
import java.io.File

/** Copia y recuperación de la base de datos alrededor de las actualizaciones (la lógica de decisión está en DbSafetyLogic.kt). */
object DbSafety {
    private const val DB = "library.db"
    private fun root(ctx: Context) = File(ctx.filesDir, "db_backup")

    /** Se llama ANTES de abrir Room. Copia library.db (+ -wal y -shm, que juntos forman el estado real) si cambió la versión de la app. */
    fun backupIfUpgrading(ctx: Context, currentCode: Int) {
        runCatching {
            val sp = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)
            val last = sp.getInt("last_run_code", 0)
            val db = ctx.getDatabasePath(DB)
            if (needsDbBackup(last, currentCode, db.exists())) {
                val size = listOf(db, File(db.path + "-wal"), File(db.path + "-shm")).filter { it.exists() }.sumOf { it.length() }
                val free = StatFs(ctx.filesDir.path).availableBytes
                if (dbBackupFits(size, free)) {
                    val dst = File(root(ctx), dbBackupFolder(last, currentCode)).apply { deleteRecursively(); mkdirs() }
                    for (f in listOf(db, File(db.path + "-wal"), File(db.path + "-shm"))) if (f.exists()) f.copyTo(File(dst, f.name), overwrite = true)
                    backupsToPrune(root(ctx).list()?.toList() ?: emptyList()).forEach { File(root(ctx), it).deleteRecursively() }
                }
            }
            sp.edit().putInt("last_run_code", currentCode).apply()
        }
    }

    /** Carpeta de la copia más reciente, o null. */
    fun latest(ctx: Context): File? = root(ctx).listFiles()?.filter { File(it, DB).exists() }
        ?.maxByOrNull { f -> Regex("^v(\\d+)-a-v(\\d+)$").matchEntire(f.name)?.groupValues?.get(2)?.toIntOrNull() ?: 0 }

    /** Vuelve a la copia previa a la última actualización. El llamador cierra la app después (la base se vuelve a abrir al arrancar). */
    fun restoreLatest(ctx: Context): Boolean = runCatching {
        val src = latest(ctx) ?: return false
        val db = ctx.getDatabasePath(DB)
        for (n in listOf(DB, "$DB-wal", "$DB-shm")) File(db.parentFile, n).delete()
        for (f in src.listFiles() ?: emptyArray()) f.copyTo(File(db.parentFile, f.name), overwrite = true)
        true
    }.getOrDefault(false)
}
