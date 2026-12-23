package com.willieman.edgedemo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64
import kotlin.math.abs

/** PillowResize against real Pillow output (fixture from tools/gen_resize_fixture.py). */
class PillowResizeTest {
    /** Same formula as pixels() in tools/gen_resize_fixture.py. */
    private fun image(w: Int, h: Int): PillowResize.Image {
        val px = IntArray(w * h)
        var s = 12345L
        for (y in 0 until h) for (x in 0 until w) {
            val rgb = IntArray(3) { c ->
                s = (s * 1103515245L + 12345L) and 0x7FFFFFFFL
                val noise = ((s shr 16) and 0x3F).toInt()
                ((((x * 7 + y * 3 + c * 60) and 0xFF) * 3 / 4) + noise) and 0xFF
            }
            px[y * w + x] = (0xFF shl 24) or (rgb[0] shl 16) or (rgb[1] shl 8) or rgb[2]
        }
        return PillowResize.Image(w, h, px)
    }

    @Test
    fun matchesPillow() {
        val text = javaClass.classLoader!!.getResource("resize_fixture.txt")!!.readText()
        val cases = text.trim().lines()
        assertEquals(7, cases.size)
        for (line in cases) {
            val (w, h, tw, th) = line.split(" ").take(4).map { it.toInt() }
            val want = Base64.getDecoder().decode(line.split(" ")[4])
            val got = PillowResize.resize(image(w, h), tw, th)
            assertEquals(tw, got.w); assertEquals(th, got.h)
            var worst = 0; var off = 0
            for (i in 0 until tw * th) {
                val p = got.px[i]
                val mine = intArrayOf((p shr 16) and 0xFF, (p shr 8) and 0xFF, p and 0xFF)
                for (c in 0 until 3) {
                    val d = abs(mine[c] - (want[3 * i + c].toInt() and 0xFF))
                    worst = maxOf(worst, d)
                    if (d != 0) off++
                }
            }
            println("${w}x$h -> ${tw}x$th: worst ${worst}, channels off by any: $off of ${tw * th * 3}")
            // Pillow's reduce divides with a fixed-point multiplier; plain rounding can differ by 1.
            assertTrue("${w}x$h: worst channel difference $worst", worst <= 1)
        }
    }
}
