# Arcadia 6.4.2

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
