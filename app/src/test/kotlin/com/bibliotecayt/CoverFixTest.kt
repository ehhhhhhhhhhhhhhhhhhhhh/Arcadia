package com.bibliotecayt.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverFixTest {
    private fun rgb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b

    /** Imagen con contenido "ruidoso" (no liso) y marco de color [frame]. */
    private fun framed(w: Int, h: Int, l: Int, t: Int, r: Int, b: Int, frame: Int): IntArray {
        val px = IntArray(w * h) { frame }
        for (y in t until h - b) for (x in l until w - r) {
            val v = ((x * 37 + y * 91) % 200) + 20
            px[y * w + x] = rgb(v, (v * 3) % 256, 255 - v)
        }
        return px
    }

    @Test fun detectsBlackBarsTopAndBottom() {
        val px = framed(100, 100, 0, 20, 0, 20, rgb(0, 0, 0))
        val r = detectBorders(px, 100, 100)
        assertEquals(CropRect(0, 20, 100, 80), r)
    }

    @Test fun detectsWhiteFrameAllSides() {
        val px = framed(100, 100, 10, 10, 10, 10, rgb(255, 255, 255))
        assertEquals(CropRect(10, 10, 90, 90), detectBorders(px, 100, 100))
    }

    @Test fun detectsDifferentWidthsPerSide() {
        val px = framed(120, 80, 6, 2, 14, 0, rgb(10, 10, 10))
        val r = detectBorders(px, 120, 80)
        assertEquals(6, r.left); assertEquals(2, r.top); assertEquals(106, r.right); assertEquals(80, r.bottom)
    }

    @Test fun noBordersMeansFullImage() {
        val px = framed(100, 100, 0, 0, 0, 0, 0)
        assertTrue(detectBorders(px, 100, 100).isFull(100, 100))
    }

    @Test fun solidImageIsNotErased() {
        val px = IntArray(100 * 100) { rgb(30, 30, 30) }
        assertTrue(detectBorders(px, 100, 100).isFull(100, 100))
    }

    @Test fun hugeBorderIsCappedAndRejected() {
        // 70 % de la imagen es negro: el contenido quedaría por debajo del 40 % → no se toca
        val px = framed(100, 100, 0, 35, 0, 35, rgb(0, 0, 0))
        assertTrue(detectBorders(px, 100, 100).isFull(100, 100))
    }

    @Test fun tinyImagesAreIgnored() {
        assertTrue(detectBorders(IntArray(100) { 0 }, 10, 10).isFull(10, 10))
    }

    @Test fun squareWithinCentersAndKeepsAlmostSquare() {
        assertEquals(CropRect(20, 0, 80, 60), squareWithin(CropRect(0, 0, 100, 60)))
        val sq = CropRect(5, 5, 65, 66)
        assertEquals(sq, squareWithin(sq))
        assertEquals(CropRect(0, 20, 60, 80), squareWithin(CropRect(0, 0, 60, 100)))
    }

    @Test fun manualSquareCropStaysInsideImage() {
        val r = squareCrop(200, 100, 1f, 0.5f, 0.5f)
        assertEquals(CropRect(50, 0, 150, 100), r)
        val z = squareCrop(200, 100, 2f, 0f, 0f)       // esquina superior izquierda, zoom 2 → lado 50
        assertEquals(CropRect(0, 0, 50, 50), z)
        val e = squareCrop(200, 100, 2f, 1f, 1f)
        assertEquals(CropRect(150, 50, 200, 100), e)
        val low = squareCrop(200, 100, 0.2f, 0.5f, 0.5f)   // zoom menor a 1 se trata como 1
        assertEquals(100, low.width)
    }

    @Test fun squareCropInWorksInsideContentArea() {
        val content = CropRect(10, 20, 110, 80)            // 100 × 60
        assertEquals(CropRect(30, 20, 90, 80), squareCropIn(content, 1f, 0.5f, 0.5f))
        val corner = squareCropIn(content, 2f, 0f, 0f)     // lado 30, pegado a la esquina del contenido
        assertEquals(CropRect(10, 20, 40, 50), corner)
        assertTrue(squareCropIn(CropRect(0, 0, 0, 0), 1f, 0.5f, 0.5f).isEmpty)
    }

    @Test fun scaleRectMapsSmallCopyToBigImage() {
        val r = scaleRect(CropRect(10, 20, 90, 80), 100, 100, 800, 800)
        assertEquals(CropRect(80, 160, 720, 640), r)
        assertEquals(CropRect(1, 1, 5, 5), scaleRect(CropRect(1, 1, 5, 5), 10, 10, 10, 10))
        val tiny = scaleRect(CropRect(0, 0, 1, 1), 400, 400, 100, 100)    // nunca queda vacío ni fuera de la imagen
        assertTrue(tiny.width >= 1 && tiny.height >= 1 && tiny.right <= 100)
    }

    @Test fun outputSideNeverUpscales() {
        assertEquals(500, coverOutputSide(500)); assertEquals(800, coverOutputSide(3000)); assertEquals(0, coverOutputSide(0))
    }

    @Test fun identityMatrixKeepsPixels() {
        val m = coverColorMatrix(CoverAdjust())
        for (c in listOf(rgb(0, 0, 0), rgb(255, 255, 255), rgb(12, 200, 99), rgb(250, 3, 80)))
            assertEquals(c, applyCoverMatrix(m, c))
        assertTrue(CoverAdjust().isIdentity)
    }

    @Test fun brightnessAddsAndClamps() {
        val up = applyCoverMatrix(coverColorMatrix(CoverAdjust(brightness = 0.5f)), rgb(100, 100, 100))
        assertEquals(rgb(150, 150, 150), up)
        assertEquals(rgb(255, 255, 255), applyCoverMatrix(coverColorMatrix(CoverAdjust(brightness = 1f)), rgb(200, 200, 200)))
        assertEquals(rgb(0, 0, 0), applyCoverMatrix(coverColorMatrix(CoverAdjust(brightness = -1f)), rgb(50, 50, 50)))
    }

    @Test fun contrastSpreadsAroundMiddleGray() {
        val m = coverColorMatrix(CoverAdjust(contrast = 0.5f))
        val dark = applyCoverMatrix(m, rgb(100, 100, 100)); val light = applyCoverMatrix(m, rgb(160, 160, 160))
        assertTrue((dark shr 16 and 0xFF) < 100); assertTrue((light shr 16 and 0xFF) > 160)
        assertEquals(rgb(128, 128, 128), applyCoverMatrix(m, rgb(128, 128, 128)))
    }

    @Test fun fullDesaturationGivesGray() {
        val c = applyCoverMatrix(coverColorMatrix(CoverAdjust(saturation = -1f)), rgb(200, 40, 90))
        assertEquals(c shr 16 and 0xFF, c shr 8 and 0xFF); assertEquals(c shr 8 and 0xFF, c and 0xFF)
        val boosted = applyCoverMatrix(coverColorMatrix(CoverAdjust(saturation = 0.5f)), rgb(200, 100, 100))
        assertTrue((boosted shr 16 and 0xFF) - (boosted and 0xFF) > 100)
    }

    @Test fun outOfRangeAdjustIsClamped() {
        assertEquals(CoverAdjust(1f, -1f, 1f), CoverAdjust(5f, -9f, 2f).clamped())
        org.junit.Assert.assertArrayEquals(coverColorMatrix(CoverAdjust(1f, 0f, 0f)), coverColorMatrix(CoverAdjust(3f, 0f, 0f)), 0f)
    }

    @Test fun enhanceBrightensDarkFlatImage() {
        val px = IntArray(100 * 100) { val v = 20 + (it % 100) / 2; rgb(v, v, v) }   // 20..69
        val p = autoEnhance(px, 100, 100)
        assertTrue(p.contrast > 0.3f); assertTrue(p.brightness > 0f)
        assertEquals(0f, p.saturation, 0f)                    // gris puro: no se toca la saturación
    }

    @Test fun enhanceLeavesBalancedImageAlone() {
        val px = IntArray(100 * 100) { val v = (it % 100) * 255 / 99; rgb(v, v, v) }
        val p = autoEnhance(px, 100, 100)
        assertEquals(0f, p.contrast, 0.001f)
        assertTrue(Math.abs(p.brightness) < 0.15f)
    }

    @Test fun enhanceBoostsDullColors() {
        val px = IntArray(100 * 100) { val v = 40 + (it % 100) * 170 / 99; rgb(v, v - 15, v - 25) }
        assertTrue(autoEnhance(px, 100, 100).saturation > 0f)
    }

    @Test fun enhanceHandlesEmptyInput() {
        assertTrue(autoEnhance(IntArray(0), 0, 0).isIdentity)
    }

    @Test fun sameAlbumByPrimaryArtistAndName() {
        assertTrue(sameAlbum("Soda Stereo", "Dynamo", "soda stereo", "DYNAMO"))
        assertTrue(sameAlbum("Calle 13, Café Tacvba", "Entren los que quieran", "Calle 13", "entren los que quieran"))
        assertFalse(sameAlbum("Soda Stereo", "Dynamo", "Soda Stereo", "Signos"))
        assertFalse(sameAlbum("A", null, "A", null)); assertFalse(sameAlbum("A", "", "A", " "))
        assertNotEquals(CropRect(0, 0, 1, 1), CropRect(0, 0, 2, 2))
    }
}
