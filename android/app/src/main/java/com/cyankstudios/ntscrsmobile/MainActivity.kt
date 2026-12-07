package com.cyankstudios.ntscrsmobile

import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import java.io.OutputStream
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {
    private val worker = Executors.newSingleThreadExecutor()
    private var sourceBitmap: Bitmap? = null
    private var resultBitmap: Bitmap? = null
    private var selectedPreset = "VHS"
    private var intensity = 0.65f
    private lateinit var preview: ImageView
    private lateinit var status: TextView
    private lateinit var processButton: Button
    private lateinit var saveButton: Button
    private lateinit var intensityLabel: TextView

    private val openImage = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        uri?.let { loadImage(it) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildInterface()
    }

    private fun buildInterface() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(16, 17, 20))
            setPadding(dp(18), dp(18), dp(18), dp(18))
        }
        val header = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        header.addView(label("NTSC-RS", 27f, Color.WHITE, true))
        header.addView(label("MOBILE VIDEO EFFECTS", 11f, Color.rgb(182, 243, 107), true).apply {
            letterSpacing = 0.12f
        })
        root.addView(header, matchWrap())

        preview = ImageView(this).apply {
            setBackgroundColor(Color.rgb(30, 32, 37))
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = "Image preview"
        }
        val previewFrame = FrameLayout(this).apply {
            setBackgroundColor(Color.rgb(30, 32, 37))
            addView(preview, FrameLayout.LayoutParams(-1, -1))
            minimumHeight = dp(220)
        }
        val previewParams = LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = dp(20) }
        root.addView(previewFrame, previewParams)

        status = label("Open an image to begin", 13f, Color.LTGRAY)
        status.setPadding(dp(2), dp(12), dp(2), dp(8))
        root.addView(status)

        root.addView(label("PRESET", 11f, Color.GRAY, true).apply { setPadding(0, dp(8), 0, dp(8)) })
        val presets = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        listOf("VHS", "Composite", "Color Bleed").forEach { name ->
            val button = Button(this).apply {
                text = name
                isAllCaps = false
                textSize = 11f
                setOnClickListener { selectedPreset = name; updatePresetButtons(presets); resultBitmap = null; saveButton.isEnabled = false }
            }
            presets.addView(button, LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(5) })
        }
        root.addView(presets)
        updatePresetButtons(presets)

        intensityLabel = label("INTENSITY  65%", 12f, Color.LTGRAY, true)
        root.addView(intensityLabel.apply { setPadding(0, dp(12), 0, 0) })
        val slider = SeekBar(this).apply {
            max = 100
            progress = 65
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, value: Int, fromUser: Boolean) {
                    intensity = value / 100f
                    intensityLabel.text = "INTENSITY  ${value}%"
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
        root.addView(slider)

        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(14), 0, 0) }
        val openButton = Button(this).apply {
            text = "Open image"
            isAllCaps = false
            setOnClickListener { openImage.launch("image/*") }
        }
        processButton = Button(this).apply {
            text = "Apply effect"
            isAllCaps = false
            setOnClickListener { processImage() }
        }
        actions.addView(openButton, LinearLayout.LayoutParams(0, dp(54), 1f).apply { marginEnd = dp(6) })
        actions.addView(processButton, LinearLayout.LayoutParams(0, dp(54), 1f))
        root.addView(actions)
        saveButton = Button(this).apply {
            text = "Save result"
            isAllCaps = false
            isEnabled = false
            setOnClickListener { saveResult() }
        }
        root.addView(saveButton, LinearLayout.LayoutParams(-1, dp(52)).apply { topMargin = dp(6) })
        setContentView(root)
    }

    private fun updatePresetButtons(container: LinearLayout) {
        for (i in 0 until container.childCount) {
            val button = container.getChildAt(i) as Button
            button.alpha = if (button.text == selectedPreset) 1f else 0.58f
        }
    }

    private fun loadImage(uri: Uri) {
        try {
            val bitmap = if (Build.VERSION.SDK_INT >= 28) {
                val source = android.graphics.ImageDecoder.createSource(contentResolver, uri)
                android.graphics.ImageDecoder.decodeBitmap(source) { decoder, _, _ -> decoder.isMutableRequired = false }
            } else {
                contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
            } ?: error("Unsupported image")
            sourceBitmap = bitmap.copy(Bitmap.Config.ARGB_8888, false)
            preview.setImageBitmap(sourceBitmap)
            status.text = "${bitmap.width} × ${bitmap.height} · Ready to process"
            resultBitmap = null
            saveButton.isEnabled = false
        } catch (error: Exception) {
            status.text = "Could not open image: ${error.localizedMessage}"
        }
    }

    private fun processImage() {
        val source = sourceBitmap ?: run { status.text = "Open an image first"; return }
        processButton.isEnabled = false
        saveButton.isEnabled = false
        status.text = "Processing with the Rust NTSC-RS engine…"
        worker.execute {
            try {
                val pixels = IntArray(source.width * source.height)
                source.getPixels(pixels, 0, source.width, 0, 0, source.width, source.height)
                val rgba = ByteArray(pixels.size * 4)
                for (i in pixels.indices) {
                    val color = pixels[i]
                    val offset = i * 4
                    rgba[offset] = Color.red(color).toByte()
                    rgba[offset + 1] = Color.green(color).toByte()
                    rgba[offset + 2] = Color.blue(color).toByte()
                    rgba[offset + 3] = Color.alpha(color).toByte()
                }
                val output = NativeEngine.processRgba(rgba, source.width, source.height, selectedPreset, intensity)
                    ?: error("Native engine rejected this image")
                val outPixels = IntArray(pixels.size)
                for (i in outPixels.indices) {
                    val offset = i * 4
                    outPixels[i] = Color.argb(output[offset + 3].toInt() and 255,
                        output[offset].toInt() and 255, output[offset + 1].toInt() and 255,
                        output[offset + 2].toInt() and 255)
                }
                val result = Bitmap.createBitmap(outPixels, source.width, source.height, Bitmap.Config.ARGB_8888)
                runOnUiThread {
                    resultBitmap = result
                    preview.setImageBitmap(result)
                    status.text = "Effect applied · ${source.width} × ${source.height}"
                    processButton.isEnabled = true
                    saveButton.isEnabled = true
                }
            } catch (error: Exception) {
                runOnUiThread {
                    status.text = "Processing failed: ${error.localizedMessage}"
                    processButton.isEnabled = true
                }
            }
        }
    }

    private fun saveResult() {
        val bitmap = resultBitmap ?: return
        try {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "ntsc-rs-${System.currentTimeMillis()}.png")
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                if (Build.VERSION.SDK_INT >= 29) put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/NTSC-RS")
            }
            val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: error("Storage provider unavailable")
            contentResolver.openOutputStream(uri)?.use { stream: OutputStream ->
                if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)) error("Image encoding failed")
            } ?: error("Could not open output stream")
            status.text = "Saved to Pictures/NTSC-RS"
        } catch (error: Exception) {
            status.text = "Save failed: ${error.localizedMessage}"
        }
    }

    private fun label(text: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        this.text = text
        textSize = size
        setTextColor(color)
        if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
    }
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
    private fun matchWrap() = LinearLayout.LayoutParams(-1, -2)

    override fun onDestroy() {
        worker.shutdown()
        super.onDestroy()
    }
}
