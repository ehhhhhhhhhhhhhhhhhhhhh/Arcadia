package com.bibliotecayt.data

import android.content.Context
import com.bibliotecayt.App

/** Datos de las canciones cuyo archivo se eliminó (año, género, sello, n.º de pista): se guardan aparte para no perderlos. */
object KeptStore {
    /** Sube con cada cambio: así las listas y el reproductor se refrescan. */
    val rev = kotlinx.coroutines.flow.MutableStateFlow(0)

    private val sp by lazy { App.instance.getSharedPreferences("kept_meta", Context.MODE_PRIVATE) }

    @Synchronized fun all(): Map<String, KeptInfo> = decodeKept(sp.getString("v", "") ?: "")

    @Synchronized fun put(vid: String, info: KeptInfo) {
        val m = all().toMutableMap(); m[vid] = info
        sp.edit().putString("v", encodeKept(m)).apply()
        rev.value++
    }

    @Synchronized fun remove(vid: String) {
        val m = all().toMutableMap()
        if (m.remove(vid) != null) sp.edit().putString("v", encodeKept(m)).apply()
    }
}
