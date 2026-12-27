package com.bibliotecayt.data

/*
 * Qué se envía a internet, a quién y para qué (pantalla "Privacidad y conexiones").
 * Está escrito a partir de las conexiones que existen en el código: cada una pasa por NetFeature,
 * y la prueba PrivacyInfoTest comprueba que no falte ninguna función ni haya textos vacíos.
 * Si se agrega una conexión nueva, hay que agregar su ficha acá (la prueba falla si no).
 */
data class NetDisclosure(val feature: NetFeature, val servers: String, val sends: String, val purpose: String)

val NET_DISCLOSURES: List<NetDisclosure> = listOf(
    NetDisclosure(NetFeature.SEARCH, "music.youtube.com y youtube.com (YouTube)",
        "Lo que escribís en el buscador, el idioma y la región, y los datos técnicos de cualquier conexión (tu dirección IP). No se usa ninguna cuenta.",
        "Mostrar canciones, álbumes y artistas."),
    NetDisclosure(NetFeature.STREAM, "youtube.com y los servidores de video de Google (googlevideo.com)",
        "El identificador de la canción que escuchás y tu dirección IP. No se usa ninguna cuenta.",
        "Reproducir canciones que no descargaste."),
    NetDisclosure(NetFeature.PREFETCH, "Los mismos que \"Escuchar en la nube\"",
        "El identificador de la próxima canción y tu dirección IP.",
        "Que saltar a la siguiente sea instantáneo."),
    NetDisclosure(NetFeature.IMAGES, "i.ytimg.com, lh3.googleusercontent.com y yt3.ggpht.com (imágenes de YouTube)",
        "La dirección de cada imagen que se muestra y tu dirección IP.",
        "Mostrar portadas, miniaturas y fotos de artistas."),
    NetDisclosure(NetFeature.LYRICS, "lrclib.net",
        "Título, artista, álbum y duración de la canción cuya letra se busca, y tu dirección IP.",
        "Traer la letra (sincronizada si existe)."),
    NetDisclosure(NetFeature.COVERS, "Los servidores de imágenes de YouTube",
        "La dirección de la portada y tu dirección IP.",
        "Guardar la portada junto con la canción."),
    NetDisclosure(NetFeature.META, "itunes.apple.com (iTunes Search), musicbrainz.org (respaldo para año y género) y YouTube (la descripción del video)",
        "Título y artista de la canción (y su álbum si lo tiene) para buscar en el catálogo de iTunes; el identificador del video para leer su descripción; y tu dirección IP.",
        "Completar álbum, año y género que faltan."),
    NetDisclosure(NetFeature.DISCOVER, "music.youtube.com (YouTube)",
        "El identificador de la canción o del artista de donde sale la radio, y tu dirección IP.",
        "Radios, canciones parecidas y descubrir artistas."),
    NetDisclosure(NetFeature.ARTISTS, "music.youtube.com (YouTube)",
        "El identificador del artista y tu dirección IP.",
        "Foto, biografía y discografía de un artista."),
    NetDisclosure(NetFeature.DOWNLOADS, "youtube.com y los servidores de video de Google, a través de yt-dlp",
        "El enlace o identificador de lo que descargás y tu dirección IP.",
        "Guardar canciones y videos en tu celular."),
    NetDisclosure(NetFeature.UPDATES, "api.github.com y github.com (proyecto yt-dlp)",
        "Solo el pedido de la última versión del motor de descarga y tu dirección IP. No se envía nada de tu biblioteca.",
        "Mantener al día el motor de descarga."),
    NetDisclosure(NetFeature.APP_UPDATE, "github.com (el repositorio de Arcadia)",
        "Solo el pedido del archivo de versión (update.json) y tu dirección IP. Si elegís actualizar, se descarga el APK desde GitHub. No se envía nada de tu biblioteca.",
        "Avisarte cuando hay una versión nueva de Arcadia."),
    NetDisclosure(NetFeature.SPOTIFY, "open.spotify.com (solo si pegás un enlace de Spotify)",
        "El enlace que pegás y tu dirección IP. Se leen únicamente datos de las canciones (título, artista, álbum), nunca audio.",
        "Importar una lista pública de Spotify.")
)

fun disclosureFor(f: NetFeature): NetDisclosure = NET_DISCLOSURES.first { it.feature == f }

/** Lo que la app guarda en el celular, para mostrarlo en la misma pantalla. */
val LOCAL_STORAGE_NOTES: List<String> = listOf(
    "Tu biblioteca, listas, favoritas y datos de las canciones: en la base de datos de la app.",
    "Cuántas veces escuchaste cada canción y, si lo dejás prendido, el historial con fecha (para estadísticas y Arcadia Froom).",
    "Letras, portadas y la caché de audio: en el almacenamiento de la app (se pueden borrar en Ajustes → Streaming y caché).",
    "El registro de datos gastados por función: solo números, sin direcciones ni contenido.",
    "Nada de esto se envía a ningún servidor propio: la app no tiene cuentas ni servidores de Arcadia."
)
