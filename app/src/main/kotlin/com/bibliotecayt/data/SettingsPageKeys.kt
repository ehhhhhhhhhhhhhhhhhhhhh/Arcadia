package com.bibliotecayt.data

/** Ajustes que se restablecen con "Restablecer esta categoría" (generado a partir de cada página de Ajustes; los que aparecen en más de una página no se incluyen). */
object SettingsPageKeys {
    val MAP: Map<String, List<String>> = mapOf(
        "look" to listOf("accent", "radius", "density", "fscale", "theme"),
        "nav" to listOf("animscale", "feedbackanim", "splashanim", "hiddentabs", "libstart2", "navdesign", "navlabels", "navstyle", "openplayer", "playermode", "startmode", "start", "swipetabs", "tabnames", "taborder2", "tabreset"),
        "gestures" to listOf("hapticoff", "hapticon", "hapticstr", "swipeon", "swipeleft", "swiperight"),
        "lib" to listOf("azindex", "fastscroll", "azletters", "azrail", "azstyle", "longpress", "sortasc", "sortkey", "sortsym"),
        "albums" to listOf("albauto", "albplay", "acols", "albbtn", "albfilter", "albsave", "albsongs", "albsort", "cratio", "albcount", "cartist", "ctitle", "singles"),
        "artists" to listOf("artprof", "radioon", "artmode", "artsort", "radiomode", "radiosmart"),
        "songs" to listOf("covautob", "dfields", "impmark", "menuhidden", "menuorder", "npfx", "pinfo", "ralbum", "rdur", "rgenre", "rquality", "rtaplinks", "rthumbs", "rtrack", "ryear"),
        "lists" to listOf("hidsys", "mppref", "recentlim"),
        "likes" to listOf("autodl", "heartact", "dlbadge", "chk_del"),
        "player" to listOf("trans", "fadesec", "normvol", "pbganim", "screenon", "mininext", "miniprog", "part", "pbgint", "pbgmode", "pbgsrc", "pdl", "pradius", "prevsec", "resume", "seekbtn", "seeksec"),
        "lyrics" to listOf("lyricsauto", "lysize", "lysync", "plyrics"),
        "meta" to listOf("metaauto"),
        "widgets" to listOf("locklyr", "widgetalpha", "widgetartist", "widgetbg", "widgetcorners", "widgetlike", "widgetshuffle", "widgettext"),
        "queue" to listOf("focus", "skip_err", "infq", "pausefade", "unplug", "qlimit", "retry_n", "tapplays"),
        "dl" to listOf("ask", "aq", "mode", "dlbackoff", "dlfast", "dllimit", "dlretries", "dlvalidate", "dldir", "par", "skipdup", "vh", "wifi"),
        "stream" to listOf("cachemb", "engine", "prefmode", "prefetch", "prefsec", "prefwifi", "sckb", "srowact", "stap", "swarm", "streamq", "streamqm"),
        "reco" to listOf("reconum", "reco", "recosaved", "recomode", "reconovel", "recooff", "recoper", "recorefresh", "recosource"),
        "power" to listOf("databadge", "datawarn", "powermode"),
        "privacy" to listOf("netrules"),
        "froom" to listOf("froomauto", "froomnotify", "froomreduce", "froomres"),
        "bg" to listOf("stopswipe"),
    )
}
