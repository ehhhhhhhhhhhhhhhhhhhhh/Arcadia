package com.bibliotecayt.data

/*
 * Clasificación central de errores de audio (pura: sin Android, se prueba en la JVM).
 *
 * Un solo lugar decide QUÉ pasó y QUÉ hacer; el servicio de reproducción, el resolvedor y la precarga usan lo mismo.
 * Regla de oro: cada error tiene una recuperación acotada (nada de reintentos infinitos) y se explica al usuario.
 */
enum class AudioError(val label: String) {
    SEARCH("error de búsqueda"),
    EXTRACT("error al obtener el audio"),
    NO_FORMATS("sin formatos de audio disponibles"),
    URL_EXPIRED("enlace de audio vencido"),
    HTTP("error del servidor"),
    BOT_WALL("YouTube pide verificación («no soy un bot») desde esta conexión"),
    AUTH("YouTube restringe este video (edad, privado, región o inicio de sesión)"),
    INCOMPATIBLE("formato o códec incompatible"),
    PLAYER_INIT("error al iniciar el reproductor"),
    READ("error de lectura"),
    NETWORK("interrupción de red"),
    TIMEOUT("tiempo de espera agotado"),
    CACHE("error de caché"),
    OTHER("error de reproducción")
}

/** Qué se sabe del fallo. Todo opcional: se clasifica con lo que haya. */
data class ErrorSignals(
    val httpCode: Int? = null,
    /** `PlaybackException.errorCodeName`, por ejemplo «ERROR_CODE_IO_NETWORK_CONNECTION_FAILED». */
    val playerCodeName: String? = null,
    val message: String? = null,
    val fromSearch: Boolean = false,
    val fromExtraction: Boolean = false,
    val fromCache: Boolean = false
)

fun classifyAudioError(e: ErrorSignals): AudioError {
    val msg = e.message?.lowercase().orEmpty()
    val code = e.playerCodeName.orEmpty()
    if (e.fromCache || "cache" in code.lowercase()) return AudioError.CACHE
    if (e.fromSearch) return if (looksLikeAuthWall(msg)) AudioError.AUTH else AudioError.SEARCH
    if ("sin conexión" in msg || "unable to resolve host" in msg || "network is unreachable" in msg) return AudioError.NETWORK
    // el servidor contestó otra cosa que no es audio: ese enlace no sirve, hay que pedir otro
    if ("no es audio" in msg) return AudioError.URL_EXPIRED
    val http = e.httpCode
    if (http != null) return when (http) {
        401 -> AudioError.AUTH
        403, 404, 410, 416 -> AudioError.URL_EXPIRED
        408 -> AudioError.TIMEOUT
        429, in 500..599 -> AudioError.HTTP
        else -> AudioError.HTTP
    }
    if (e.fromExtraction || code.isEmpty()) {
        if (looksLikeBotWall(msg)) return AudioError.BOT_WALL
        if (looksLikeAuthWall(msg)) return AudioError.AUTH
        if ("requested format" in msg || "no video formats" in msg || "no formats" in msg || "format is not available" in msg) return AudioError.NO_FORMATS
        if (e.fromExtraction) return when {
            "timed out" in msg || "tardó demasiado" in msg || "se agotó" in msg -> AudioError.TIMEOUT
            "unable to resolve host" in msg || "unknownhost" in msg || "network is unreachable" in msg || "sin conexión" in msg -> AudioError.NETWORK
            else -> AudioError.EXTRACT
        }
    }
    return when (code) {
        "ERROR_CODE_IO_NETWORK_CONNECTION_FAILED" -> AudioError.NETWORK
        "ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT", "ERROR_CODE_TIMEOUT" -> AudioError.TIMEOUT
        "ERROR_CODE_IO_BAD_HTTP_STATUS", "ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE" -> AudioError.URL_EXPIRED
        "ERROR_CODE_IO_FILE_NOT_FOUND", "ERROR_CODE_IO_NO_PERMISSION", "ERROR_CODE_IO_CLEARTEXT_NOT_PERMITTED" -> AudioError.READ
        "ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE" -> AudioError.URL_EXPIRED
        "ERROR_CODE_IO_UNSPECIFIED" -> AudioError.READ
        "ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED", "ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED",
        "ERROR_CODE_DECODING_FORMAT_UNSUPPORTED", "ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES",
        "ERROR_CODE_DECODER_QUERY_FAILED" -> AudioError.INCOMPATIBLE
        // un contenedor «malformado» casi siempre es caché mezclada o cortada: se limpia esa canción y se vuelve a pedir
        "ERROR_CODE_PARSING_CONTAINER_MALFORMED", "ERROR_CODE_PARSING_MANIFEST_MALFORMED" -> AudioError.CACHE
        "ERROR_CODE_DECODING_FAILED" -> AudioError.CACHE
        "ERROR_CODE_DECODER_INIT_FAILED", "ERROR_CODE_AUDIO_TRACK_INIT_FAILED", "ERROR_CODE_AUDIO_TRACK_WRITE_FAILED",
        "ERROR_CODE_AUDIO_TRACK_OFFLOAD_INIT_FAILED", "ERROR_CODE_AUDIO_TRACK_OFFLOAD_WRITE_FAILED" -> AudioError.PLAYER_INIT
        else -> if (e.fromExtraction) AudioError.EXTRACT else AudioError.OTHER
    }
}

/** Puente con la escalera de recuperación que ya existe (`recoverStep`). */
fun AudioError.toFailKind(): FailKind = when (this) {
    AudioError.NETWORK, AudioError.HTTP -> FailKind.NETWORK
    AudioError.TIMEOUT -> FailKind.TIMEOUT
    AudioError.URL_EXPIRED, AudioError.EXTRACT, AudioError.NO_FORMATS, AudioError.SEARCH -> FailKind.EXPIRED
    AudioError.BOT_WALL -> FailKind.BLOCKED
    AudioError.AUTH -> FailKind.RESTRICTED
    AudioError.INCOMPATIBLE -> FailKind.INCOMPATIBLE
    AudioError.CACHE -> FailKind.BAD_DATA
    AudioError.READ, AudioError.PLAYER_INIT, AudioError.OTHER -> FailKind.OTHER
}

/** ¿Tiene sentido pedir una URL nueva? (la actual venció, es de otra red o la rechazaron) */
fun AudioError.needsNewUrl(): Boolean = this == AudioError.URL_EXPIRED || this == AudioError.EXTRACT || this == AudioError.NO_FORMATS

/** ¿Hay que limpiar de la caché los datos de ESTA canción? Solo cuando los datos guardados pueden estar mezclados o dañados. */
fun AudioError.purgesSongCache(): Boolean = this == AudioError.CACHE

/** ¿Hay que probar otro formato (peldaño COMPAT de yt-dlp)? */
fun AudioError.needsOtherFormat(): Boolean = this == AudioError.INCOMPATIBLE || this == AudioError.NO_FORMATS

/** Un error de red no justifica cambiar de motor: primero se recupera la conexión. */
fun AudioError.isTransient(): Boolean = this == AudioError.NETWORK || this == AudioError.TIMEOUT || this == AudioError.HTTP
