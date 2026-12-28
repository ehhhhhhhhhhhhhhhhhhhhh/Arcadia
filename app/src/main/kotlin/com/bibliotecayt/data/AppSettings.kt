package com.bibliotecayt.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.mutableStateOf
import kotlin.reflect.KProperty

/** Preferencia observable por Compose y persistida en SharedPreferences. */
class Pref<T>(private val sp: SharedPreferences, private val key: String, private val def: T) {
    private val state = mutableStateOf(load())

    init { registry[key] = this }

    /** Vuelve al valor de fábrica (y borra lo guardado). */
    fun reset() {
        state.value = def
        sp.edit().remove(key).apply()
    }

    companion object {
        private val registry = HashMap<String, Pref<*>>()
        /** "Restablecer esta categoría": devuelve cuántos ajustes volvieron a su valor de fábrica. */
        fun resetKeys(keys: Collection<String>): Int = keys.count { k -> registry[k]?.also { it.reset() } != null }
    }

    @Suppress("UNCHECKED_CAST")
    private fun load(): T = when (def) {
        is Boolean -> sp.getBoolean(key, def) as T
        is Int -> sp.getInt(key, def) as T
        else -> sp.getString(key, def as String) as T
    }

    operator fun getValue(thisRef: Any?, property: KProperty<*>): T = state.value

    operator fun setValue(thisRef: Any?, property: KProperty<*>, value: T) {
        if (state.value == value) return
        state.value = value
        val e = sp.edit()
        when (value) {
            is Boolean -> e.putBoolean(key, value)
            is Int -> e.putInt(key, value)
            else -> e.putString(key, value as String)
        }
        e.apply()
    }
}

class AppSettings(ctx: Context) {
    val sp: SharedPreferences = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)

    // ---- Apariencia ----
    var themeMode by Pref(sp, "theme", "system")          // system | light | dark | amoled
    var accent by Pref(sp, "accent", "arcadia")      // arcadia (violeta + coral del logo) | dynamic (del sistema) | colores sueltos
    var fontScale by Pref(sp, "fscale", 100)
    var cornerRadius by Pref(sp, "radius", 16)
    var density by Pref(sp, "density", "normal")          // compact | normal | comfy

    // ---- Navegación ----
    var navStyle by Pref(sp, "navstyle", "classic")          // tabs (una pestaña por sección) | classic (Biblioteca con secciones adentro)
    var tabOrder by Pref(sp, "taborder2", "home,search,library,albums,artists,lists,videos,player,downloads,config")
    var hiddenTabs by Pref(sp, "hiddentabs", "downloads")
    var startTab by Pref(sp, "start", "library")
    var startMode by Pref(sp, "startmode", "tab")           // ask = preguntar una vez | tab = pestaña fija | last = la última | home = Inicio
    var lastTab by Pref(sp, "lasttab", "")                   // última pestaña usada (para startMode = last)
    var playerMode by Pref(sp, "playermode", "overlay")         // both = pestaña y superpuesto | overlay = solo superpuesto | tab = solo pestaña
    var navLabels by Pref(sp, "navlabels", "always")      // always | selected | never
    var libStart by Pref(sp, "libstart2", 3)              // modo clásico: 0 listas, 1 álbumes, 2 artistas, 3 canciones, 4 videos
    var tabTapReset by Pref(sp, "tabreset", true)         // tocar la pestaña activa: volver atrás / ir arriba
    var swipeTabs by Pref(sp, "swipetabs", true)          // deslizar para cambiar de pestaña
    var openPlayerOnPlay by Pref(sp, "openplayer", false) // al tocar una canción, ir a la pestaña del reproductor

    // ---- Biblioteca ----
    var albumColumns by Pref(sp, "acols", 3)
    var coverRatio by Pref(sp, "cratio", "square")        // square | r43
    var showCoverTitle by Pref(sp, "ctitle", true)
    var showCoverArtist by Pref(sp, "cartist", true)
    var singlesAsAlbums by Pref(sp, "singles", true)
    var rowThumbs by Pref(sp, "rthumbs", true)
    var rowAlbum by Pref(sp, "ralbum", true)
    var rowTapLinks by Pref(sp, "rtaplinks", true)        // tocar el artista / el álbum en la fila abre su pantalla
    var rowDuration by Pref(sp, "rdur", true)
    var showDownloadBadge by Pref(sp, "dlbadge", true)    // check azul en lo descargado
    var tapCheckDeletes by Pref(sp, "chk_del", true)      // tocar el check azul ofrece eliminar el archivo descargado
    var showAlbumCount by Pref(sp, "albcount", false)
    var albumSort by Pref(sp, "albsort", 0)               // 0 nombre, 1 artista, 2 recientes
    var sortKey by Pref(sp, "sortkey", "artist")           // orden de la biblioteca: title | artist | album | added | duration | plays | last | year | size | random
    var sortAsc by Pref(sp, "sortasc", true)
    var sortSymbols by Pref(sp, "sortsym", "last")        // números y símbolos: first | mixed | last
    var rowYear by Pref(sp, "ryear", true)               // año en las filas
    var artistSort by Pref(sp, "artsort", 0)              // 0 nombre, 1 cantidad de canciones
    var longPress by Pref(sp, "longpress", "select")        // menu | select

    // ---- Me gusta (♥) ----
    var heartAction by Pref(sp, "heartact", "like")       // like | pick | download | ask
    var autoDownloadLiked by Pref(sp, "autodl", false)
    var notifLike by Pref(sp, "notiflike", true)

    // ---- Cola ----
    var pauseFade by Pref(sp, "pausefade", true)           // al pausar, el volumen baja de a poco
    var infiniteQueue by Pref(sp, "infq", "all")          // off | cloud | all
    var queueLimit by Pref(sp, "qlimit", 0)               // 0 = sin límite
    var tapPlaysList by Pref(sp, "tapplays", true)

    // ---- Reproductor y audio ----
    var playerArt by Pref(sp, "part", "large")
    var playerShowLyrics by Pref(sp, "plyrics", true)     // tarjeta de letra abajo del reproductor
    var lyricsSize by Pref(sp, "lysize", 25)              // sp
    var lyricsSynced by Pref(sp, "lysync", true)          // resaltar la línea que suena si hay letra sincronizada
    var playerOutputBtn by Pref(sp, "pout", true)         // botón de salida de audio (dispositivos) en el reproductor
    var playerDownloadBtn by Pref(sp, "pdl", true)        // botón de descarga (check azul) junto al ♥
    var resumePlayback by Pref(sp, "resume", true)        // recordar cola, posición, repetir y aleatorio al cerrar la app
    var playerRadius by Pref(sp, "pradius", 24)
    var seekButtons by Pref(sp, "seekbtn", true)
    var seekSeconds by Pref(sp, "seeksec", 10)
    var miniNext by Pref(sp, "mininext", true)
    var miniProgress by Pref(sp, "miniprog", true)
    var keepScreenOn by Pref(sp, "screenon", false)
    var pauseOnUnplug by Pref(sp, "unplug", true)
    var audioFocus by Pref(sp, "focus", true)
    var autoSkipOnError by Pref(sp, "skip_err", true)      // si una canción no se puede reproducir tras reintentar: pasar a la siguiente (con aviso)
    var retryAttempts by Pref(sp, "retry_n", 4)           // intentos antes de rendirse con una canción

    // ---- Streaming y caché ----
    var streamQuality by Pref(sp, "streamq", "best")      // best | low
    var cacheMb by Pref(sp, "cachemb", 256)               // tope de la caché de audio (se aplica al reiniciar)
    var prefetch by Pref(sp, "prefetch", true)            // precargar la próxima canción
    var streamQualityMobile by Pref(sp, "streamqm", "best")
    var prefetchWifiOnly by Pref(sp, "prefwifi", false)
    var prefetchMode by Pref(sp, "prefmode", "smart")        // smart = 25 s de la siguiente + el resto mientras suena; full = la siguiente entera
    var engine by Pref(sp, "engine", "ytdlp")                // ytdlp | innertube | race (ver EngineMode)
    var prefetchSeconds by Pref(sp, "prefsec", 25)

    // ---- Gestos de deslizar, vibración y nombres propios ----
    var swipeEnabled by Pref(sp, "swipeon", false)          // deslizar una canción hace algo (apagado de fábrica: choca con deslizar entre pestañas)
    var swipeRight by Pref(sp, "swiperight", "next")        // hacia la derecha
    var swipeLeft by Pref(sp, "swipeleft", "queue")         // hacia la izquierda
    var hapticOn by Pref(sp, "hapticon", true)              // vibración al tocar (interruptor general)
    var hapticOff by Pref(sp, "hapticoff", "like,player,nav") // secciones con la vibración apagada
    var hapticStrength by Pref(sp, "hapticstr", "medium")   // light / medium / strong
    var vocab by Pref(sp, "vocab", "")                      // nombres propios: "id=singular|plural" por línea

    // ---- Escuchar desde la búsqueda ----
    var searchWarm by Pref(sp, "swarm", 1)                 // cuántos resultados se dejan "listos" de antemano (0 = ninguno)
    var searchTapMode by Pref(sp, "stap", "inherit")       // inherit / list / single
    var searchRowAction by Pref(sp, "srowact", "next")     // botón rápido en cada resultado: next / queue / none
    var searchCloseKb by Pref(sp, "sckb", true)            // al tocar un resultado se esconde el teclado
    var nowPlayingFx by Pref(sp, "npfx", true)             // efecto de "está sonando" en las filas
    var coverAutoBorders by Pref(sp, "covautob", false)    // sacar bordes lisos al elegir una portada de la galería

    // ---- Recomendaciones ----
    var recoEnabled by Pref(sp, "reco", true)
    var recoCount by Pref(sp, "reconum", 3)
    var recoPerList by Pref(sp, "recoper", 14)
    var recoIncludeSaved by Pref(sp, "recosaved", false)
    var recoMode by Pref(sp, "recomode", "balanced")        // similar / balanced / discover
    var recoSource by Pref(sp, "recosource", "recent")         // all / likes / history / recent
    var recoNovelty by Pref(sp, "reconovel", "any")         // any / unseen / newArtists
    var recoOff by Pref(sp, "recooff", "")                  // secciones apagadas (ver RECO_SECTIONS)
    var recoRefreshHours by Pref(sp, "recorefresh", 12)         // horas entre actualizaciones solas (0 = solo a mano)

    // ---- Descargas ----
    var askEachTime by Pref(sp, "ask", true)              // hoja de opciones al descargar un link
    var defaultMode by Pref(sp, "mode", "audio")
    var audioQuality by Pref(sp, "aq", "original")        // original (M4A) | saver (MP3 96k) | min (MP3 64k)
    var videoHeight by Pref(sp, "vh", 720)
    var parallel by Pref(sp, "par", 2)
    var wifiOnly by Pref(sp, "wifi", false)
    var dlRetries by Pref(sp, "dlretries", 5)
    var dlLimitRate by Pref(sp, "dllimit", "0")            // 0 = sin límite; 500K, 1M, 2M
    var skipDuplicates by Pref(sp, "skipdup", true)
    var downloadDir by Pref(sp, "dldir", "")              // "" = carpeta de la app; si no, carpeta elegida (SAF)

    // ---- Listas del sistema ----
    var hiddenSysLists by Pref(sp, "hidsys", "")          // ids separados por coma
    var recentLimit by Pref(sp, "recentlim", 0)           // cuántas en "Agregadas recientemente" (0 = sin límite)
    var mostPlayedPeriod by Pref(sp, "mppref", "all")     // week | month | all

    // ---- Widgets y extras ----
    var widgetAlpha by Pref(sp, "widgetalpha", 85)        // opacidad del fondo de los widgets (0 transparente … 100 sólido)
    var widgetBg by Pref(sp, "widgetbg", "dark")                 // color del fondo (ver WIDGET_BGS)
    var widgetCorners by Pref(sp, "widgetcorners", "round")      // round | square
    var widgetText by Pref(sp, "widgettext", "normal")           // small | normal | large
    var widgetArtist by Pref(sp, "widgetartist", true)
    var widgetShuffle by Pref(sp, "widgetshuffle", true)         // botón aleatorio (widget grande)
    var widgetLike by Pref(sp, "widgetlike", true)               // botón ♥ (widget grande)
    var egg by Pref(sp, "egg", false)       // sorpresa escondida (se activa en Mantenimiento tocando 🥚 diez veces)

    // ---- Segundo plano / motor ----
    var stopOnSwipe by Pref(sp, "stopswipe", false)
    var autoUpdate by Pref(sp, "upd", true)
    var lastUpdateMs by Pref(sp, "lastupd", "0")
    var onboardDone by Pref(sp, "onb_done", false)         // el asistente de bienvenida ya se completó o se salteó
    var appUpdateAuto by Pref(sp, "appupd_auto", true)   // avisar de versiones nuevas de Arcadia (consulta liviana, como mucho 2 veces por día)

    // =====================================================================================
    //  ARCADIA
    // =====================================================================================

    // ---- Ahorro de datos y batería ----
    var powerMode by Pref(sp, "powermode", "normal")       // normal | performance | saver | ultra
    var netRules by Pref(sp, "netrules", "")                // "feature=rule;..." (auto | any | wifi | never); vacío = sigue el modo
    var dataBadge by Pref(sp, "databadge", false)           // mostrar los datos móviles gastados hoy en el reproductor
    var dataWarnMb by Pref(sp, "datawarn", 0)               // aviso al pasar este tope mensual de datos móviles (0 = sin aviso)

    // ---- Navegación y velocidad ----
    var navDesign by Pref(sp, "navdesign", "classic")       // compact | classic | modern
    var tabNames by Pref(sp, "tabnames", "")                // "clave=Nombre;clave=Nombre"
    var animScale by Pref(sp, "animscale", 70)              // 0 = sin animaciones; 50 muy rápidas; 70 rápidas; 100 normales; 140 lentas
    var transition by Pref(sp, "trans", "normal")           // normal | gapless (sin pausas) | fade (fundido entre canciones)
    var fadeSec by Pref(sp, "fadesec", 4)                    // duración del fundido (s)
    var normalizeVolume by Pref(sp, "normvol", false)       // normalización de volumen entre canciones (no viene activada)
    var playerBgAnim by Pref(sp, "pbganim", false)          // fondo del reproductor con movimiento lento mientras suena
    var lockLyrics by Pref(sp, "locklyr", true)             // el widget «Letra» se actualiza con la letra sincronizada
    var feedbackAnim by Pref(sp, "feedbackanim", true)      // rebote breve al marcar ❤️ o agregar a la cola
    var splashAnim by Pref(sp, "splashanim", true)          // animación de entrada del logo al abrir la app
    var ytClient by Pref(sp, "ytclient", "")                // cliente de YouTube elegido por «Medir y optimizar yt-dlp» ("" = el normal)
    var ytClientDay by Pref(sp, "ytclientday", 0)           // día (desde 1970) en que se eligió
    var ytAuto by Pref(sp, "ytauto", true)                  // medir y elegir solo el cliente más rápido de yt-dlp (en segundo plano)

    // ---- Reproductor ----
    var playerBgMode by Pref(sp, "pbgmode", if (sp.getString("pbg", "cover") == "theme") "off" else "smooth")
    var playerBgSource by Pref(sp, "pbgsrc", "mix")          // de dónde sale el color: mix (mezcla) | dominant (el que más predomina) | edges (cada borde ilumina hacia su lado)
    var playerBgIntensity by Pref(sp, "pbgint", 85)          // fuerza del brillo de los bordes (30..100 %)
    var prevRestartSec by Pref(sp, "prevsec", 5)            // "anterior": si pasaron más de N s vuelve al inicio; 0 = siempre la anterior
    var playerInfo by Pref(sp, "pinfo", "album")            // datos bajo el título: lista separada por comas (album,year,genre,trackNo)

    // ---- Álbumes ----
    var albumSaveMode by Pref(sp, "albsave", "songLike")   // cuándo se guarda un álbum solo (ver AlbumSaveLogic.kt)
    var albumAutoComplete by Pref(sp, "albauto", false)     // al guardar una canción con álbum, completar el álbum solo
    var albumAutoPlay by Pref(sp, "albplay", true)         // también al empezar a sonar una canción con álbum
    var albumCompleteBtn by Pref(sp, "albbtn", true)        // botón "Completar álbum"
    var albumSongsMode by Pref(sp, "albsongs", "saved")     // saved (solo las que guardaste) | all (álbum completo) | both
    var albumListFilter by Pref(sp, "albfilter", "library") // library (como antes) | hearted (con ♥) | heard (escuchaste aunque sea una)
    var albumManualOrder by Pref(sp, "albmanual", "")       // claves de álbum separadas por \u0002 (orden manual)

    // ---- Artistas y radios ----
    var artistProfiles by Pref(sp, "artprof", true)        // perfiles completos (foto, bio, discografía)
    var artistMode by Pref(sp, "artmode", "all")            // followed | all | both
    var radioEnabled by Pref(sp, "radioon", true)           // permitir radios (si está apagado se ocultan los botones de radio)
    var radioSmart by Pref(sp, "radiosmart", true)          // radios con filtros de coherencia
    var radioMode by Pref(sp, "radiomode", "artist")       // artist | similar | discover

    // ---- Biblioteca ----
    var azIndex by Pref(sp, "azindex", true)
    var fastScroll by Pref(sp, "fastscroll", true)          // manija de desplazamiento rápido cuando no hay índice A–Z
    var azLetters by Pref(sp, "azletters", true)            // mostrar la letra grande al arrastrar
    var azRail by Pref(sp, "azrail", true)                  // mostrar el indicador lateral
    var azStyle by Pref(sp, "azstyle", "rail")              // rail | wheel | bubble
    var rowGenre by Pref(sp, "rgenre", true)
    var rowTrackNo by Pref(sp, "rtrack", false)
    var rowQuality by Pref(sp, "rquality", false)
    var detailFields by Pref(sp, "dfields", "album,year,genre,trackNo,duration,label,quality,size,path")
    var menuHidden by Pref(sp, "menuhidden", "")            // ids de acciones del menú ⋮ que se ocultan
    var menuOrder by Pref(sp, "menuorder", "")              // orden del menú ⋮ (ids separados por coma)
    var importMarker by Pref(sp, "impmark", true)           // símbolo en canciones importadas de otro lado
    var metaAuto by Pref(sp, "metaauto", true)              // completar año y datos extra solos

    // ---- Descargas ----
    var dlValidate by Pref(sp, "dlvalidate", true)          // revisar el archivo al terminar
    var dlFast by Pref(sp, "dlfast", true)                  // descarga rápida: audio original directo, sin yt-dlp ni conversión
    var dlBackoff by Pref(sp, "dlbackoff", true)            // esperas progresivas entre reintentos

    // ---- Copias y almacenamiento ----

    // ---- Privacidad ----
    var logHistory by Pref(sp, "loghistory", true)          // registrar reproducciones (estadísticas y Froom)
    var lyricsAuto by Pref(sp, "lyricsauto", true)         // buscar la letra sola al abrir la tarjeta

    // ---- Arcadia Froom ----
    var froomNotify by Pref(sp, "froomnotify", false)       // avisar cuando hay un resumen nuevo (solo mientras la app está activa)
    var froomAutoplay by Pref(sp, "froomauto", true)        // las historias pasan solas
    var froomRes by Pref(sp, "froomres", 720)               // ancho del MP4 vertical: 720 (720×1280) | 1080 (1080×1920)
    var froomReduce by Pref(sp, "froomreduce", false)       // sin movimiento: sin pasar solas, sin fundidos
    var froomOffered by Pref(sp, "froomoffered", 0)         // clave del último resumen avisado (ver froomOffer)

    // ---- Widgets ----
}
