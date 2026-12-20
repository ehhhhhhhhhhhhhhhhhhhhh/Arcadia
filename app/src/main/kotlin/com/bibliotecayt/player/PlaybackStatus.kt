package com.bibliotecayt.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Lo que el usuario tiene que saber de la reproducción cuando algo no anda: "Reintentando…", "Sin conexión…" o "No pude
 * reproducir X" (con Reintentar / Siguiente). El servicio y la pantalla viven en el mismo proceso, así que comparten este estado.
 */
object PlaybackStatus {
    var message by mutableStateOf<String?>(null)
        private set

    /** true = se dejó de intentar y se espera al usuario (botones Reintentar / Siguiente). */
    var waitingUser by mutableStateOf(false)
        private set

    /** Lo registra el servicio mientras vive: reintenta la canción actual desde cero (enlace nuevo, yt-dlp). */
    @Volatile var retryHook: (() -> Unit)? = null

    fun info(msg: String) { message = msg; waitingUser = false }
    fun stuck(msg: String) { message = msg; waitingUser = true }
    fun clear() { if (message != null || waitingUser) { message = null; waitingUser = false } }
    fun retryNow() { retryHook?.invoke() }
}
