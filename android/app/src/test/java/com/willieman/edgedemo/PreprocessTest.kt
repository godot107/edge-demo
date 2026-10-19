package com.willieman.edgedemo

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class PreprocessTest {
    private val c = Contract(listOf("cat", "dog"), 144, 128,
                             floatArrayOf(0.485f, 0.456f, 0.406f), floatArrayOf(0.229f, 0.224f, 0.225f))

    @Test fun shorterSideGoesToSize() {
        assertEquals(Pair(192, 144), Preprocess.resizedSize(500, 375, 144))
        assertEquals(Pair(144, 245), Preprocess.resizedSize(294, 500, 144))
    }

    @Test fun bigPhotosArePreShrunkLikePillow() {
        assertEquals(2, Preprocess.reduceFactor(1280, 1024, 180, 144))   // the Persian_269 case
        assertEquals(1, Preprocess.reduceFactor(500, 375, 192, 144))
    }

    @Test fun cropIsCentred() {
        assertEquals(Pair(8, 8), Preprocess.cropOrigin(144, 144, c))
        assertEquals(Pair(32, 8), Preprocess.cropOrigin(192, 144, c))
    }

    @Test fun normalisesChannelsFirst() {
        val n = 128 * 128
        val px = IntArray(n) { 0xFF000000.toInt() or (255 shl 16) }   // pure red
        val x = Preprocess.toInput(px, c)
        assertEquals((1f - 0.485f) / 0.229f, x[0], 1e-5f)            // R plane first
        assertEquals((0f - 0.456f) / 0.224f, x[n], 1e-5f)            // then G
        assertEquals((0f - 0.406f) / 0.225f, x[2 * n + n - 1], 1e-5f) // then B
    }

    @Test fun softmaxSumsToOne() {
        val p = Preprocess.softmax(floatArrayOf(4.11f, -3.17f))
        assertEquals(1f, p.sum(), 1e-6f)
        assertArrayEquals(floatArrayOf(0.99931f, 0.00069f), p, 1e-4f)
    }
}
