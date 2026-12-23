package com.willieman.edgedemo

import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * Pillow's `Image.resize(size, BILINEAR, reducing_gap=3.0)` in pure Kotlin, on ARGB pixels.
 *
 * Why: pet-cnn trained on images Pillow resized. Android's Bitmap.createScaledBitmap samples
 * only the nearest 2x2 pixels, so a big shrink aliases and the model scores the photo
 * differently (self-check gaps up to 2.6 logits). Pillow instead
 *  1. box-averages by a whole factor per axis (`reduce`), when the shrink is 3x or more, and
 *  2. resizes with a bilinear filter widened to the shrink (anti-aliased), horizontal pass
 *     then vertical, in 22-bit fixed point with 8-bit rounding between the passes.
 * Ported from Pillow 12 (Image.resize/_get_safe_box, libImaging Reduce.c and Resample.c).
 * Alpha is ignored (photos are opaque); output pixels are 0xFFRRGGBB.
 */
object PillowResize {
    private const val PRECISION_BITS = 32 - 8 - 2

    class Image(val w: Int, val h: Int, val px: IntArray) {
        init { require(px.size == w * h) { "expected ${w * h} pixels, got ${px.size}" } }
    }

    fun resize(src: Image, outW: Int, outH: Int, reducingGap: Double = 3.0): Image {
        if (src.w == outW && src.h == outH) return src
        var img = src
        var box = doubleArrayOf(0.0, 0.0, src.w.toDouble(), src.h.toDouble())
        val fx = max(1, ((box[2] - box[0]) / outW / reducingGap).toInt())
        val fy = max(1, ((box[3] - box[1]) / outH / reducingGap).toInt())
        if (fx > 1 || fy > 1) {
            // _get_safe_box: bilinear support 1.0 - 0.5, scaled by the shrink.
            val sx = 0.5 * (box[2] - box[0]) / outW
            val sy = 0.5 * (box[3] - box[1]) / outH
            val rb = intArrayOf(
                max(0, (box[0] - sx).toInt()), max(0, (box[1] - sy).toInt()),
                min(src.w, ceil(box[2] + sx).toInt()), min(src.h, ceil(box[3] + sy).toInt()),
            )
            img = reduce(src, fx, fy, rb)
            box = doubleArrayOf(
                (box[0] - rb[0]) / fx, (box[1] - rb[1]) / fy,
                (box[2] - rb[0]) / fx, (box[3] - rb[1]) / fy,
            )
        }
        return resample(img, outW, outH, box)
    }

    /** Box average over fx x fy blocks of `box`; partial blocks at the edges average what they have. */
    fun reduce(src: Image, fx: Int, fy: Int, box: IntArray): Image {
        val bw = box[2] - box[0]
        val bh = box[3] - box[1]
        val ow = (bw + fx - 1) / fx
        val oh = (bh + fy - 1) / fy
        val out = IntArray(ow * oh)
        for (oy in 0 until oh) {
            val y0 = box[1] + oy * fy
            val y1 = min(y0 + fy, box[3])
            for (ox in 0 until ow) {
                val x0 = box[0] + ox * fx
                val x1 = min(x0 + fx, box[2])
                var r = 0L; var g = 0L; var b = 0L
                for (y in y0 until y1) for (x in x0 until x1) {
                    val p = src.px[y * src.w + x]
                    r += (p shr 16) and 0xFF; g += (p shr 8) and 0xFF; b += p and 0xFF
                }
                val n = ((y1 - y0) * (x1 - x0)).toLong()
                out[oy * ow + ox] = argb(((r + n / 2) / n).toInt(), ((g + n / 2) / n).toInt(), ((b + n / 2) / n).toInt())
            }
        }
        return Image(ow, oh, out)
    }

    /** Fixed-point bilinear coefficients for one axis (Resample.c precompute_coeffs + normalize_coeffs_8bpc). */
    class Coeffs(val start: IntArray, val count: IntArray, val k: Array<IntArray>)

    fun coeffs(inSize: Int, in0: Double, in1: Double, outSize: Int): Coeffs {
        val scale = (in1 - in0) / outSize
        val filterScale = max(scale, 1.0)
        val support = 1.0 * filterScale
        val ss = 1.0 / filterScale
        val start = IntArray(outSize)
        val count = IntArray(outSize)
        val k = Array(outSize) { IntArray(0) }
        for (xx in 0 until outSize) {
            val center = in0 + (xx + 0.5) * scale
            val xmin = max(0, (center - support + 0.5).toInt())          // C cast truncates toward 0
            val xmax = min(inSize, (center + support + 0.5).toInt()) - xmin
            val w = DoubleArray(max(xmax, 0)) { x ->
                val t = (x + xmin - center + 0.5) * ss
                if (t > -1.0 && t < 1.0) 1.0 - kotlin.math.abs(t) else 0.0
            }
            val sum = w.sum()
            start[xx] = xmin
            count[xx] = w.size
            k[xx] = IntArray(w.size) { x ->
                val v = if (sum != 0.0) w[x] / sum else w[x]
                if (v < 0) (-0.5 + v * (1 shl PRECISION_BITS)).toInt() else (0.5 + v * (1 shl PRECISION_BITS)).toInt()
            }
        }
        return Coeffs(start, count, k)
    }

    private fun clip8(v: Long): Int = (v shr PRECISION_BITS).toInt().coerceIn(0, 255)

    /** Pillow's two-pass resample over a (possibly fractional) source box. */
    fun resample(src: Image, outW: Int, outH: Int, box: DoubleArray): Image {
        var img = src
        val needH = outW != src.w || box[0] != 0.0 || box[2] != outW.toDouble()
        val needV = outH != src.h || box[1] != 0.0 || box[3] != outH.toDouble()
        if (needH) {
            val c = coeffs(img.w, box[0], box[2], outW)
            val out = IntArray(outW * img.h)
            for (y in 0 until img.h) {
                val row = y * img.w
                for (xx in 0 until outW) {
                    var r = 1L shl (PRECISION_BITS - 1); var g = r; var b = r
                    val ks = c.k[xx]; val s = c.start[xx]
                    for (i in ks.indices) {
                        val p = img.px[row + s + i]; val kv = ks[i].toLong()
                        r += ((p shr 16) and 0xFF) * kv; g += ((p shr 8) and 0xFF) * kv; b += (p and 0xFF) * kv
                    }
                    out[y * outW + xx] = argb(clip8(r), clip8(g), clip8(b))
                }
            }
            img = Image(outW, img.h, out)
        }
        if (needV) {
            val c = coeffs(img.h, box[1], box[3], outH)
            val out = IntArray(img.w * outH)
            for (yy in 0 until outH) {
                val ks = c.k[yy]; val s = c.start[yy]
                for (x in 0 until img.w) {
                    var r = 1L shl (PRECISION_BITS - 1); var g = r; var b = r
                    for (i in ks.indices) {
                        val p = img.px[(s + i) * img.w + x]; val kv = ks[i].toLong()
                        r += ((p shr 16) and 0xFF) * kv; g += ((p shr 8) and 0xFF) * kv; b += (p and 0xFF) * kv
                    }
                    out[yy * img.w + x] = argb(clip8(r), clip8(g), clip8(b))
                }
            }
            img = Image(img.w, outH, out)
        }
        return img
    }

    private fun argb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
}
