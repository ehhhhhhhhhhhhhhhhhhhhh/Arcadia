package com.bibliotecayt.data

/*
 * Encuadre de fotos de PERSONAS (artistas) dentro de círculos y miniaturas. Puro: se prueba en la JVM.
 * Siempre se LLENA el marco (sin bandas ni bordes) y nunca se deforma:
 *  - fotos cuadradas, verticales o muy altas: recorte anclado hacia ARRIBA, donde está la cara;
 *  - fotos muy anchas (banners): recorte centrado.
 * No hay punto focal por imagen (no se puede detectar la cara sin librerías extra).
 */
enum class PhotoFit { CROP_TOP, CROP_CENTER }

const val PHOTO_FOCUS_Y = -0.45f      // -1 = arriba del todo, 0 = centro

/** [aspect] = ancho / alto de la imagen original. Si no se conoce (<= 0) se asume cuadrada. */
fun photoFit(aspect: Float): PhotoFit {
    if (aspect <= 0f || aspect.isNaN()) return PhotoFit.CROP_TOP
    return if (aspect > 1.6f) PhotoFit.CROP_CENTER else PhotoFit.CROP_TOP
}
