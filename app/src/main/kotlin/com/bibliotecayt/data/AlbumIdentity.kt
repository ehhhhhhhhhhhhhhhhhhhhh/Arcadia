package com.bibliotecayt.data

/*
 * Identidad de los álbumes favoritos.
 *
 * Problema (confirmado por código): el favorito de un álbum se guardaba con la clave "artista+nombre" normalizada.
 * Dos álbumes distintos con el mismo nombre y artista (un sencillo y el álbum que lleva el mismo título, una edición
 * normal y otra de aniversario, etc.) compartían esa clave: quitarle el corazón a uno se lo quitaba al otro.
 *
 * Ahora el favorito de una edición de YouTube Music se guarda con la referencia "yt:<browseId>", que es única por edición.
 * Las filas antiguas (clave "artista+nombre") siguen valiendo, pero solo para UNA edición: la última vínculada a esa clave.
 * Nada de esto toca canciones, me gusta de canciones, historial, descargas ni listas: solo decide qué filas de
 * "álbumes favoritos" se agregan o se quitan.
 */

const val REMOTE_ALBUM_PREFIX = "yt:"

fun remoteAlbumRef(browseId: String): String = REMOTE_ALBUM_PREFIX + browseId
fun isRemoteAlbumRef(ref: String): Boolean = ref.startsWith(REMOTE_ALBUM_PREFIX)
fun browseIdOfRef(ref: String): String? = if (isRemoteAlbumRef(ref)) ref.removePrefix(REMOTE_ALBUM_PREFIX).ifBlank { null } else null

/** ¿Una fila antigua (clave [key]) vale para la edición [browseId]? Sí si no hay otra edición vinculada a esa clave. */
private fun legacyApplies(key: String, browseId: String?, links: Map<String, String>): Boolean {
    val linked = links[key]
    return browseId == null || linked == null || linked == browseId
}

/**
 * ¿Es favorito este álbum?
 * - [browseId] != null: se mira una edición concreta (página abierta de YouTube Music).
 * - [browseId] == null: se mira un álbum de la biblioteca solo por su(s) clave(s).
 * [links] = clave de biblioteca → browseId vinculado (tabla album_cache).
 */
fun albumFavState(refs: Set<String>, browseId: String?, keys: Set<String>, links: Map<String, String>): Boolean {
    if (browseId != null && remoteAlbumRef(browseId) in refs) return true
    for (k in keys) {
        if (k in refs && legacyApplies(k, browseId, links)) return true
        if (browseId == null) links[k]?.let { if (remoteAlbumRef(it) in refs) return true }
    }
    return false
}

sealed interface FavPlan {
    data class Add(val ref: String) : FavPlan
    data class Remove(val refs: List<String>) : FavPlan
}

/**
 * Qué hacer al tocar el corazón del álbum. Quitar solo quita las referencias de ESTE álbum (nunca las de otra edición
 * con el mismo nombre). [primaryKey] es la clave que se usa cuando todavía no se conoce la edición.
 */
fun planFavToggle(refs: Set<String>, browseId: String?, keys: Set<String>, primaryKey: String, links: Map<String, String>): FavPlan {
    if (!albumFavState(refs, browseId, keys, links)) {
        return FavPlan.Add(if (browseId != null) remoteAlbumRef(browseId) else primaryKey)
    }
    val out = LinkedHashSet<String>()
    if (browseId != null && remoteAlbumRef(browseId) in refs) out.add(remoteAlbumRef(browseId))
    for (k in keys) {
        if (k in refs && legacyApplies(k, browseId, links)) out.add(k)
        if (browseId == null) links[k]?.let { if (remoteAlbumRef(it) in refs) out.add(remoteAlbumRef(it)) }
    }
    return FavPlan.Remove(out.toList())
}

/**
 * Cuando la clave de biblioteca [key] pasa de estar vinculada a [oldBrowseId] a [newBrowseId], un favorito antiguo con esa
 * clave pertenecía a la edición anterior: se convierte en "yt:<oldBrowseId>" para que no "salte" a la nueva.
 * Devuelve la referencia nueva, o null si no hay nada que convertir.
 */
fun legacyFavMigration(refs: Set<String>, key: String, oldBrowseId: String?, newBrowseId: String): String? =
    if (key in refs && oldBrowseId != null && oldBrowseId != newBrowseId && remoteAlbumRef(oldBrowseId) !in refs) remoteAlbumRef(oldBrowseId) else null

/**
 * Los favoritos que se muestran como entradas propias porque no son un álbum de la biblioteca:
 * - una referencia "yt:<id>" se oculta si algún álbum de la biblioteca ya está vinculado a esa edición;
 * - una clave antigua se oculta si está en la biblioteca o si su edición ya aparece como "yt:<id>".
 */
fun favOnlyRefs(favRefs: List<String>, libraryKeys: Set<String>, links: Map<String, String>): List<String> {
    val refSet = favRefs.toSet()
    val linkedEditions = libraryKeys.mapNotNull { links[it] }.toSet()
    return favRefs.filter { r ->
        val b = browseIdOfRef(r)
        if (b != null) b !in linkedEditions
        else r !in libraryKeys && links[r]?.let { remoteAlbumRef(it) in refSet } != true
    }.distinct()
}
