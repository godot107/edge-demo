package com.willieman.edgedemo

import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The preprocessing contract from pet-cnn (assets/pet.json): shorter side -> size, centre crop
 * size, centre crop crop, scale to 0-1, ImageNet mean/std, channels first. Pure Kotlin so the
 * JVM unit tests can check it without a phone.
 */
data class Contract(
    val classes: List<String>,
    val size: Int,
    val crop: Int,
    val mean: FloatArray,
    val std: FloatArray,
)

object Preprocess {
    /** Size of the image after "shorter side -> size" (same rounding as Pillow in pet-cnn). */
    fun resizedSize(w: Int, h: Int, size: Int): Pair<Int, Int> {
        val s = size.toDouble() / min(w, h)
        return Pair(max(size, (w * s).roundToInt()), max(size, (h * s).roundToInt()))
    }

    /**
     * Pillow (reducing_gap=3) first shrinks by a whole factor, then resizes. Returns that factor
     * (1 = no pre-shrink). Without it a 1280-px photo scored differently in the browser.
     */
    fun reduceFactor(w: Int, h: Int, targetW: Int, targetH: Int): Int =
        max(1, floor(min(w.toDouble() / targetW, h.toDouble() / targetH) / 3.0).toInt())

    /** Top-left corner of the model's crop inside the resized image. */
    fun cropOrigin(w: Int, h: Int, c: Contract): Pair<Int, Int> {
        val off = (c.size - c.crop) / 2
        return Pair((w - c.size) / 2 + off, (h - c.size) / 2 + off)
    }

    /** ARGB pixels of the crop (row-major, crop x crop) -> NCHW floats, normalised. */
    fun toInput(argb: IntArray, c: Contract): FloatArray {
        val n = c.crop * c.crop
        require(argb.size == n) { "expected $n pixels, got ${argb.size}" }
        val x = FloatArray(3 * n)
        for (i in 0 until n) {
            val p = argb[i]
            val rgb = intArrayOf((p shr 16) and 0xFF, (p shr 8) and 0xFF, p and 0xFF)
            for (ch in 0 until 3) {
                x[ch * n + i] = (rgb[ch] / 255f - c.mean[ch]) / c.std[ch]
            }
        }
        return x
    }

    fun softmax(z: FloatArray): FloatArray {
        val m = z.max()
        val e = z.map { exp((it - m).toDouble()) }
        val s = e.sum()
        return e.map { (it / s).toFloat() }.toFloatArray()
    }
}
