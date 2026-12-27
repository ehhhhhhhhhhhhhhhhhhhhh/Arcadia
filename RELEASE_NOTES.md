# Arcadia 6.4.3

**No se compiló ni se probó en un celular** (sin Android SDK ni YouTube en este entorno); pasan las 489 pruebas JVM y las verificaciones estáticas.

## Lo que mostró «Medir yt-dlp» en tu teléfono
- Arranque: 10–16 s la primera vez, pero una ejecución completa posterior con un cliente de YouTube tardó ~4 s en total. Es decir: el arranque lento es la carga en frío (Android saca de la memoria los archivos de Python y yt-dlp), no el programa.
- Extracción normal: 26 s siempre. Descontando el arranque en caliente, ~22 s son del método normal de YouTube (desafío de JavaScript y varios clientes web), aunque yt-dlp sí detecta QuickJS.
- El cliente `android_vr` respondió rápido pero sin audio utilizable («Requested format is not available»).

## Cambios
- **Medir y optimizar yt-dlp** (Ajustes → Mantenimiento): además de medir, prueba varios clientes de YouTube (`android_vr`, `tv`, `web_embedded`, `web_safari`, `mweb`, `ios`), exige que la URL de audio responda de verdad y deja elegido el más rápido si le gana con claridad (30 %) al método normal. Ese cliente se usa en las canciones; si falla 3 veces seguidas se vuelve al método normal solo. Los métodos de respaldo no heredan el cliente elegido.
- **Calentamiento al abrir la app:** se arranca yt-dlp una vez (sin red) para que la primera canción no pague la carga en frío. No corre con poca memoria ni en modo «InnerTube primero».
- **Buscador mucho más rápido:** las canciones aparecen apenas llegan (álbumes, artistas y el orden por disco se suman después); la búsqueda de YouTube Music se usa siempre para buscar (antes, en «Only YouTube-DLP», cada búsqueda arrancaba Python); yt-dlp queda de respaldo si no devuelve nada; los artistas que escuchaste ya no se recalculan en cada búsqueda; una búsqueda nueva ya no la pisa una vieja.
- **Descargas mucho más rápidas** (Ajustes → Al descargar → «Descarga rápida», activada): el audio original (M4A) se baja directo por la misma fuente que el reproductor, sin arrancar yt-dlp ni convertir con ffmpeg, y lee de la caché de reproducción lo que ya esté (una canción ya escuchada completa se descarga al instante). Mientras se baja una canción se van resolviendo las URLs de las siguientes de la cola. Si la vía rápida falla, pasa sola al método completo. MP3, Opus y videos siguen con el método completo. Contrapartida: el archivo no lleva etiquetas incrustadas (título, artista y portada quedan guardados en Arcadia); apagando el ajuste vuelve el método anterior.
- Se quitó el corazón al lado de «Seguir» en la pantalla del artista.
- El diagnóstico ahora interpreta bien la carga en frío (antes decía que Python era lento).

## Pendiente (requiere dispositivo)
Ejecutar «Medir y optimizar yt-dlp» (unos minutos) y ver qué cliente elige; no hay forma de saber desde acá cuál funcionará en tu red. Si ninguno le gana al método normal, el siguiente paso es resolver el desafío de JavaScript con un motor más rápido.

### Corrección importante: canciones que no cargaban ("3 intentos y vuelve a intentar")
- Causa: cada ejecución de yt-dlp tenía un tope fijo de 35 s. En un teléfono lento o con poca memoria el arranque en frío más la extracción pasan de ese tiempo: se cortaba el proceso casi terminado, el reintento volvía a empezar de cero y fallaba igual (y esos reintentos mantenían ocupado a yt-dlp, por lo que la medición ni siquiera podía empezar).
- Ahora el tope se adapta al teléfono (120 s sin datos o en frío; luego el triple de lo que tardó de verdad, entre 75 y 150 s) y el presupuesto total por canción sube a 150 s.
- «Medir y optimizar yt-dlp»: el reloj corre desde que yt-dlp tiene el turno; si se estaban pidiendo canciones lo dice con claridad (en vez de contarlo como fallo), no cambia ningún ajuste y una medición sucia no se da por buena.
- Optimización automática en segundo plano (se puede apagar en Ajustes): mide y elige sola el cliente más rápido, solo cuando no suena nada.

### Velocidad de yt-dlp en el teléfono (la causa de fondo)
- yt-dlp 2026.12.12 usa por defecto el cliente `tv_samsung`, cuyo desafío de JavaScript se resuelve con QuickJS y vuelve a procesar el código del reproductor de YouTube (~5 MB) en CADA ejecución (10-16 s en un teléfono). Trae su caché de reproductor procesado apagada y sin opción para prenderla.
- Arcadia ahora instala un plugin mínimo de yt-dlp que prende esa caché (falla en silencio si yt-dlp cambia ese detalle) y comparte una sola caché persistente entre reproducción y descargas. Otros proyectos midieron 17 s → 2,6 s con el mismo yt-dlp. Al abrir la app, si la caché está fría, se prepara sola en segundo plano para que la primera canción no la pague.
- La medición automática ahora prueba primero «clientes por defecto sin tv_samsung» (no necesitan resolver el desafío).
- Año y género: se completan también al empezar a sonar una canción de la biblioteca, se revisan de a poco mientras la app esté abierta (no una sola vez) y hay respaldo en MusicBrainz (gratis, sin cuenta) cuando iTunes no tiene la canción.

