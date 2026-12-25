package com.bibliotecayt.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** ¿Hay conexión ahora? Observable desde la interfaz; lo actualiza el aviso de red de Android (ver App). */
object Connectivity {
    var isOnline by mutableStateOf(true)
        private set

    fun refresh() { isOnline = runCatching { Net.hasNetwork() }.getOrDefault(true) }
}
