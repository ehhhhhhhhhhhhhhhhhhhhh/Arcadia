package com.bibliotecayt.data

import android.content.Context
import com.bibliotecayt.App
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Artistas favoritos (♥ del perfil). Independiente de «Seguir» (tabla followed_artists). Ver FavArtistLogic.kt. */
object FavArtists {
    private val sp by lazy { App.instance.getSharedPreferences("fav_artists", Context.MODE_PRIVATE) }
    private val _all by lazy { MutableStateFlow(decodeFavArtists(sp.getString("v", "") ?: "")) }
    val all: StateFlow<Map<String, FavArtist>> get() = _all

    @Synchronized fun toggle(name: String, browseId: String?, thumb: String?) {
        val next = toggleFavArtist(_all.value, FavArtist(norm(name), name, browseId, thumb, System.currentTimeMillis()))
        _all.value = next
        sp.edit().putString("v", encodeFavArtists(next.values)).apply()
    }
}
