package com.bibliotecayt.data

import coil.map.Mapper
import coil.request.Options
import coil.size.Dimension
import okhttp3.Interceptor
import okhttp3.Response

/**
 * Pide cada imagen de internet del tamaño con que se va a mostrar (una fila de 48 dp no necesita 544 px).
 * Se aplica a todas las portadas y fotos que carga Coil; las rutas locales no se tocan.
 */
class SizedUrlMapper : Mapper<String, String> {
    override fun map(data: String, options: Options): String? {
        if (!data.startsWith("http")) return null
        val w = (options.size.width as? Dimension.Pixels)?.px ?: return null
        val h = (options.size.height as? Dimension.Pixels)?.px ?: w
        val px = imageBucket(maxOf(w, h), NetPolicy.smallImages())
        val out = thumbSized(data, px)
        return if (out == data) null else out
    }
}

/** Todas las imágenes de internet pasan por acá: respeta el modo de consumo y suma al medidor de datos. */
class NetImageInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        NetPolicy.check(NetFeature.IMAGES)
        val resp = chain.proceed(chain.request())
        val len = resp.body?.contentLength() ?: -1L
        if (len > 0) DataMeter.add("images", len + 400)
        return resp
    }
}
