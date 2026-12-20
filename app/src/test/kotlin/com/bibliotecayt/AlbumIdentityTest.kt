package com.bibliotecayt

import com.bibliotecayt.data.*
import org.junit.Assert.*
import org.junit.Test

/**
 * Pruebas de la lógica de favoritos de álbumes. Simulan los datos en memoria (no usan Room): comprueban qué filas se agregan
 * o se quitan y que el resto de los datos (canciones, me gusta, historial, descargas, listas) no se toca.
 */
class AlbumIdentityTest {
    private val k = albumKeyOf("Artista", "Hello")           // mismo nombre y artista para el sencillo y el álbum
    private val single = "BROWSE_SINGLE"
    private val album = "BROWSE_ALBUM"

    /** Mini modelo: favoritos de álbumes + datos que NUNCA deben cambiar al tocar el corazón de un álbum. */
    private class World(
        val favs: MutableSet<String> = mutableSetOf(),
        val links: MutableMap<String, String> = mutableMapOf(),
        val songs: Set<String> = setOf("s1", "s2", "s3"),
        val songLikes: Set<String> = setOf("s1", "s3"),
        val history: Set<String> = setOf("s1", "s2"),
        val downloads: Set<String> = setOf("s2"),
        val playlistEntries: Set<String> = setOf("p1:s1", "p1:s2")
    ) {
        fun toggle(key: String, browseId: String?) {
            when (val p = planFavToggle(favs, browseId, setOf(key), key, links)) {
                is FavPlan.Add -> favs.add(p.ref)
                is FavPlan.Remove -> favs.removeAll(p.refs.toSet())
            }
        }
        fun isFav(key: String, browseId: String?) = albumFavState(favs, browseId, setOf(key), links)
    }

    @Test fun twoEditionsWithTheSameNameAreIndependent() {
        val w = World()
        w.toggle(k, single)                 // 1-2: darle corazón al sencillo
        w.toggle(k, album)                  // 3: darle corazón al álbum del mismo nombre
        assertTrue(w.isFav(k, single)); assertTrue(w.isFav(k, album))
        w.toggle(k, single)                 // 4: quitarle el corazón al sencillo
        assertFalse(w.isFav(k, single))
        assertTrue("el otro álbum conserva su corazón", w.isFav(k, album))
        assertEquals(setOf(remoteAlbumRef(album)), w.favs)
    }

    @Test fun unlikingAnAlbumNeverTouchesOtherData() {
        val w = World()
        val before = listOf(w.songs, w.songLikes, w.history, w.downloads, w.playlistEntries)
        w.toggle(k, album); w.toggle(k, album); w.toggle(k, album); w.toggle(k, album)
        assertEquals(before, listOf(w.songs, w.songLikes, w.history, w.downloads, w.playlistEntries))
        assertTrue(w.favs.isEmpty())
    }

    @Test fun planRemoveOnlyListsAlbumRefs() {
        val refs = setOf(remoteAlbumRef(album), remoteAlbumRef(single))
        val p = planFavToggle(refs, album, setOf(k), k, emptyMap()) as FavPlan.Remove
        assertEquals(listOf(remoteAlbumRef(album)), p.refs)
    }

    @Test fun legacyRowAppliesToTheLinkedEditionOnly() {
        val w = World(favs = mutableSetOf(k), links = mutableMapOf(k to album))
        assertTrue(w.isFav(k, album))
        assertFalse("el sencillo no hereda el favorito viejo", w.isFav(k, single))
        w.toggle(k, single)                                  // lo agrega solo al sencillo
        assertEquals(setOf(k, remoteAlbumRef(single)), w.favs)
        w.toggle(k, album)                                   // quita la fila vieja, no la del sencillo
        assertEquals(setOf(remoteAlbumRef(single)), w.favs)
    }

    @Test fun legacyRowWithoutKnownLinkKeepsWorking() {
        val w = World(favs = mutableSetOf(k))
        assertTrue(w.isFav(k, null))                         // álbum de la biblioteca
        assertTrue(w.isFav(k, album))                        // y una edición sin otro vínculo
        w.toggle(k, null)
        assertTrue(w.favs.isEmpty())
    }

    @Test fun libraryAlbumIsFavWhenItsLinkedEditionIs() {
        val w = World(favs = mutableSetOf(remoteAlbumRef(album)), links = mutableMapOf(k to album))
        assertTrue(w.isFav(k, null))
        w.toggle(k, null)                                    // desde la biblioteca se quita la edición vinculada
        assertTrue(w.favs.isEmpty())
    }

    @Test fun togglingWithoutKnownEditionUsesTheLibraryKey() {
        val w = World()
        w.toggle(k, null)
        assertEquals(setOf(k), w.favs)
        w.toggle(k, null)
        assertTrue(w.favs.isEmpty())
    }

    @Test fun migrationKeepsTheOldFavoriteOnItsOwnEdition() {
        val refs = setOf(k)
        assertEquals(remoteAlbumRef(album), legacyFavMigration(refs, k, album, single))
        assertNull(legacyFavMigration(refs, k, null, single))                   // no se sabe a cuál pertenecía
        assertNull(legacyFavMigration(refs, k, album, album))                   // mismo vínculo: nada que mover
        assertNull(legacyFavMigration(emptySet(), k, album, single))            // no era favorito
        assertNull(legacyFavMigration(setOf(k, remoteAlbumRef(album)), k, album, single))
    }

    @Test fun afterMigrationEachEditionKeepsItsOwnState() {
        val w = World(favs = mutableSetOf(k), links = mutableMapOf(k to album))
        legacyFavMigration(w.favs, k, album, single)?.let { w.favs.remove(k); w.favs.add(it) }
        w.links[k] = single                                  // ahora la clave apunta al sencillo
        assertTrue(w.isFav(k, album))
        assertFalse(w.isFav(k, single))
    }

    @Test fun favOnlyEntriesHideWhatTheLibraryAlreadyShows() {
        val libKeys = setOf(k)
        val links = mapOf(k to album)
        val refs = listOf(remoteAlbumRef(album), remoteAlbumRef(single), k, "otra\u0001cosa")
        // yt:album ya está en la biblioteca (vinculado a k), k está en la biblioteca; quedan el sencillo y la clave suelta
        assertEquals(listOf(remoteAlbumRef(single), "otra\u0001cosa"), favOnlyRefs(refs, libKeys, links))
    }

    @Test fun favOnlyHidesLegacyRowWhenItsEditionIsAlsoListed() {
        val refs = listOf("x\u0001y", remoteAlbumRef("B1"))
        assertEquals(listOf(remoteAlbumRef("B1")), favOnlyRefs(refs, emptySet(), mapOf("x\u0001y" to "B1")))
    }

    @Test fun refHelpers() {
        assertEquals("yt:abc", remoteAlbumRef("abc"))
        assertEquals("abc", browseIdOfRef("yt:abc"))
        assertNull(browseIdOfRef("artista\u0001album"))
        assertNull(browseIdOfRef("yt:"))
    }
}
