package com.willieman.edgedemo

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

class MainActivity : AppCompatActivity() {
    private val worker = Executors.newSingleThreadExecutor()
    private val models = mutableMapOf<String, Classifier>()
    private val cameraOn = AtomicBoolean(false)
    private var cameraProvider: ProcessCameraProvider? = null

    private lateinit var preview: PreviewView
    private lateinit var still: ImageView
    private lateinit var verdict: TextView
    private lateinit var probs: TextView
    private lateinit var timing: TextView
    private lateinit var report: TextView

    private val askCamera = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startCamera() else verdict.text = "Camera permission denied: use Photo instead"
    }

    private val pickPhoto = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@registerForActivityResult
        stopCamera()
        lifecycleScope.launch {
            val bmp = withContext(Dispatchers.IO) {
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(contentResolver, uri)) { d, _, _ ->
                    d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE          // getPixels needs a CPU bitmap
                }
            }
            show(withContext(Dispatchers.Default) { model().classify(bmp) })
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()   // status-bar icons follow light/dark theme (were white on white on Android 15+)
        setContentView(R.layout.activity_main)
        preview = findViewById(R.id.preview)
        still = findViewById(R.id.still)
        verdict = findViewById(R.id.verdict)
        probs = findViewById(R.id.probs)
        timing = findViewById(R.id.timing)
        report = findViewById(R.id.report)

        findViewById<Button>(R.id.camera).setOnClickListener { if (cameraOn.get()) stopCamera() else requestCamera() }
        findViewById<Button>(R.id.pick).setOnClickListener {
            pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
        findViewById<Button>(R.id.selfcheck).setOnClickListener { selfCheck() }
        // No permission prompt at launch: the camera is asked for only when the Camera button is tapped.
    }

    /** The int8 model only (11 MB; agrees with the full-precision model on 98.5% of test photos). */
    private fun model(name: String = "int8"): Classifier =
        synchronized(models) { models.getOrPut(name) { Classifier(this, "pet_$name.onnx") } }

    private fun requestCamera() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            startCamera()
        } else {
            askCamera.launch(Manifest.permission.CAMERA)
        }
    }

    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            val provider = future.get()
            cameraProvider = provider
            val previewUse = Preview.Builder().build().also { it.surfaceProvider = preview.surfaceProvider }
            val analysis = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)   // drop frames, never queue
                .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                .build()
            analysis.setAnalyzer(worker) { frame -> analyse(frame) }
            provider.unbindAll()
            provider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, previewUse, analysis)
            cameraOn.set(true)
            preview.visibility = View.VISIBLE
            still.visibility = View.GONE
        }, ContextCompat.getMainExecutor(this))
    }

    private fun stopCamera() {
        cameraProvider?.unbindAll()
        cameraOn.set(false)
    }

    private fun analyse(frame: ImageProxy) {
        frame.use {
            val rotation = it.imageInfo.rotationDegrees
            var bmp = it.toBitmap()
            if (rotation != 0) {
                bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(rotation.toFloat()) }, true)
            }
            val r = model().classify(bmp)
            runOnUiThread { if (cameraOn.get()) show(r, showSeen = false) }
        }
    }

    private fun show(r: Classifier.Result, showSeen: Boolean = true) {
        val c = model().contract
        val best = if (r.probs[0] >= r.probs[1]) 0 else 1
        verdict.text = c.classes[best].replaceFirstChar { it.uppercase() }
        probs.text = c.classes.indices.joinToString("   ") { "${c.classes[it]} ${"%.1f".format(100 * r.probs[it])}%" }
        timing.text = "Answered in ${"%.1f".format(r.ms)} ms on this phone"
        if (showSeen) {
            still.setImageBitmap(r.seen)
            still.visibility = View.VISIBLE
            preview.visibility = View.GONE
        }
    }

    /** The same parity check as the web page: test photos vs the logits Python computed. */
    private fun selfCheck() {
        stopCamera()
        report.text = "Running…"
        lifecycleScope.launch {
            val text = withContext(Dispatchers.Default) {
                val golden = JSONObject(assets.open("samples/golden.json").bufferedReader().readText())
                val lines = mutableListOf<String>()
                var worst = 0f
                var flips = 0
                for (name in listOf("int8")) {
                    for (f in golden.keys()) {
                        val bmp = assets.open("samples/$f").use { BitmapFactory.decodeStream(it) }
                        val z = model(name).classify(bmp).logits
                        val ref = golden.getJSONObject(f).getJSONArray("logits_$name")
                        val diff = z.indices.maxOf { abs(z[it] - ref.getDouble(it).toFloat()) }
                        val same = (z[0] > z[1]) == (ref.getDouble(0) > ref.getDouble(1))
                        worst = maxOf(worst, diff)
                        if (!same) flips++
                        lines += "%-5s %-30s diff %.3f %s".format(name, f.take(30), diff, if (same) "same" else "DIFFERENT")
                    }
                }
                "Largest score difference %.3f; answers that differ from Python: %d of %d\n\n".format(worst, flips, lines.size) +
                    lines.joinToString("\n")
            }
            report.text = text
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        worker.shutdown()
        models.values.forEach { it.close() }
    }
}
