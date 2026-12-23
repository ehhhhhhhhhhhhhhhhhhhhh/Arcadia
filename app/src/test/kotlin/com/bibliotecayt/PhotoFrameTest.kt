package com.bibliotecayt

import com.bibliotecayt.data.*
import org.junit.Assert.*
import org.junit.Test

class PhotoFrameTest {
    @Test fun squareAndNearSquareFillTheCircle() {
        assertEquals(PhotoFit.CROP_TOP, photoFit(1f))
        assertEquals(PhotoFit.CROP_TOP, photoFit(0.75f))     // retrato 3:4
        assertEquals(PhotoFit.CROP_TOP, photoFit(1.5f))      // 3:2
    }

    @Test fun extremeShapesStillFillTheFrame() {
        assertEquals(PhotoFit.CROP_CENTER, photoFit(2.4f))   // banner: centrado
        assertEquals(PhotoFit.CROP_TOP, photoFit(0.4f))      // cuerpo entero: arriba (cara)
        PhotoFit.values().forEach { assertTrue(it == PhotoFit.CROP_TOP || it == PhotoFit.CROP_CENTER) }
    }

    @Test fun unknownAspectIsSafe() {
        assertEquals(PhotoFit.CROP_TOP, photoFit(0f))
        assertEquals(PhotoFit.CROP_TOP, photoFit(Float.NaN))
        assertTrue(PHOTO_FOCUS_Y < 0f)
    }
}
