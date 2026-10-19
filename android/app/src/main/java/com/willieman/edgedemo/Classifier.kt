package com.willieman.edgedemo

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import org.json.JSONObject
import java.nio.FloatBuffer
import kotlin.math.ceil

/** One ONNX model from assets plus the preprocessing contract that goes with it. */
class Classifier(context: Context, modelAsset: String) : AutoCloseable {
    val contract: Contract
    private val env = OrtEnvironment.getEnvironment()
    private val session: OrtSession

    init {
        val j = JSONObject(context.assets.open("pet.json").bufferedReader().readText())
        val arr = { key: String -> j.getJSONArray(key).let { a -> FloatArray(a.length()) { a.getDouble(it).toFloat() } } }
        contract = Contract(
            classes = j.getJSONArray("classes").let { a -> List(a.length()) { a.getString(it) } },
            size = j.getInt("size"),
            crop = j.getInt("crop"),
            mean = arr("mean"),
            std = arr("std"),
        )
        val opts = OrtSession.SessionOptions().apply { setIntraOpNumThreads(2) }
        session = env.createSession(context.assets.open(modelAsset).readBytes(), opts)
    }

    data class Result(val logits: FloatArray, val probs: FloatArray, val ms: Double, val seen: Bitmap)

    /** Any bitmap (camera frame or photo) -> logits, probabilities, timing and the model's view. */
    fun classify(bitmap: Bitmap): Result {
        val c = contract
        val (w, h) = Preprocess.resizedSize(bitmap.width, bitmap.height, c.size)
        val f = Preprocess.reduceFactor(bitmap.width, bitmap.height, w, h)
        var src = bitmap
        if (f > 1) {
            src = Bitmap.createScaledBitmap(src, ceil(bitmap.width / f.toDouble()).toInt(),
                                            ceil(bitmap.height / f.toDouble()).toInt(), true)
        }
        val resized = Bitmap.createScaledBitmap(src, w, h, true)
        val (left, top) = Preprocess.cropOrigin(w, h, c)
        val seen = Bitmap.createBitmap(resized, left, top, c.crop, c.crop)
        val px = IntArray(c.crop * c.crop)
        seen.getPixels(px, 0, c.crop, 0, 0, c.crop, c.crop)
        val x = Preprocess.toInput(px, c)

        val t = System.nanoTime()
        val logits = OnnxTensor.createTensor(env, FloatBuffer.wrap(x), longArrayOf(1, 3, c.crop.toLong(), c.crop.toLong())).use { input ->
            session.run(mapOf("input" to input)).use { out ->
                @Suppress("UNCHECKED_CAST")
                (out[0].value as Array<FloatArray>)[0]
            }
        }
        val ms = (System.nanoTime() - t) / 1e6
        return Result(logits, Preprocess.softmax(logits), ms, seen)
    }

    override fun close() = session.close()
}
