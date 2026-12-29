# Arcadia 7.0.1

Arreglo de reproducción: canciones que no cargaban con «HTTP 206» o «formato incompatible». La app tomaba una lista de YouTube en vez del audio y la dejaba guardada.
Las canciones que quedaron rotas en la caché se limpian solas al abrir.
Si un intento falla, el siguiente usa de verdad otra forma de pedir el audio, y ya no se repite durante minutos.
«Sin pausas» y «Fundido» sin microcortes: solo se recorta el final, después del último sonido.
Se quitó tocar artista o álbum en las filas (sigue en el menú de cada canción).
