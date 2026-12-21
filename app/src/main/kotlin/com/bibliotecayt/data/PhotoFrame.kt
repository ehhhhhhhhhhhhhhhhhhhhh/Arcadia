package com.bibliotecayt.data

/*
 * Encuadre de fotos de PERSONAS (artistas) dentro de círculos y miniaturas. Puro: se prueba en la JVM.
 * El recorte central automático corta cabezas en fotos verticales; acá:
 *  - fotos casi cuadradas o algo alargadas: se llena el círculo (Crop) pero anclado hacia ARRIBA, donde está la cara;
 *  - fotos muy anchas o muy altas (banners, cuerpo entero): se muestran COMPLETAS (Fit), aunque queden bandas libres.
 * Nunca se estira ni se deforma la imagen. No hay punto focal por imagen (no se puede detectar la cara sin librerías extra).
 */
enum class PhotoFit { CROP_TOP, FIT }

const val PHOTO_FOCUS_Y = -0.45f      // -1 = arriba del todo, 0 = centro

/** [aspect] = ancho / alto de la imagen original. Si no se conoce (<= 0) se asume cuadrada. */
fun photoFit(aspect: Float): PhotoFit {
    if (aspect <= 0f || aspect.isNaN()) return PhotoFit.CROP_TOP
    return if (aspect in 0.62f..1.6f) PhotoFit.CROP_TOP else PhotoFit.FIT
}
