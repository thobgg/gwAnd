package de.bgghome.gwand

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.NotFoundException
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * QR-Code von Gramps Desktop (Erweiterung api4gramps-desktop) mit der Kamera lesen. Gibt nur einen Verbinden-Link
 * (https://gwand.bgg-home.de/connect…) zurueck; eingeloest wird er im ViewModel erst nach der Rueckfrage.
 * Kamera ueber CameraX, Erkennung mit ZXing core (Java, ohne Google-Dienste). Die Kamera-Erlaubnis wird erst hier gefragt.
 */
class QrScanActivity : ComponentActivity() {

    private lateinit var vorschau: PreviewView
    private lateinit var hinweis: TextView
    private val fertig = AtomicBoolean(false)
    private lateinit var arbeiter: ExecutorService
    private val leser = MultiFormatReader().apply {
        setHints(mapOf(DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE)))
    }

    private val erlaubnis = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) starten() else { setResult(RESULT_CANCELED); finish() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        arbeiter = Executors.newSingleThreadExecutor()
        vorschau = PreviewView(this)
        hinweis = TextView(this).apply {
            setText(R.string.qr_hinweis)
            setTextColor(Color.WHITE)
            setBackgroundColor(0x99000000.toInt())
            textSize = 16f
            gravity = Gravity.CENTER
            val p = (16 * resources.displayMetrics.density).toInt()
            setPadding(p, p, p, p * 3)
        }
        setContentView(FrameLayout(this).apply {
            addView(vorschau, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
            addView(hinweis, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))
        })
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) starten()
        else erlaubnis.launch(Manifest.permission.CAMERA)
    }

    private fun starten() {
        val zukunft = ProcessCameraProvider.getInstance(this)
        zukunft.addListener({
            val kamera = zukunft.get()
            val bild = Preview.Builder().build().also { it.setSurfaceProvider(vorschau.surfaceProvider) }
            val analyse = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
            analyse.setAnalyzer(arbeiter) { b -> b.use(::lesen) }
            kamera.unbindAll()
            runCatching { kamera.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, bild, analyse) }
                .onFailure { setResult(RESULT_CANCELED); finish() }
        }, ContextCompat.getMainExecutor(this))
    }

    /** Helligkeitsebene (Y) des Kamerabilds an ZXing; die Zeilenlaenge kann breiter sein als das Bild. */
    private fun lesen(b: ImageProxy) {
        if (fertig.get()) return
        val ebene = b.planes[0]
        val zeile = ebene.rowStride
        val daten = ByteArray(zeile * b.height)
        val puffer = ebene.buffer
        puffer.get(daten, 0, minOf(puffer.remaining(), daten.size))
        val quelle = PlanarYUVLuminanceSource(daten, zeile, b.height, 0, 0, b.width, b.height, false)
        val text = try {
            leser.decodeWithState(BinaryBitmap(HybridBinarizer(quelle))).text
        } catch (_: NotFoundException) {
            null
        } catch (_: Exception) {
            null
        } finally {
            leser.reset()
        } ?: return
        if (text.startsWith(PRAEFIX)) {
            if (fertig.compareAndSet(false, true)) runOnUiThread {
                setResult(RESULT_OK, Intent().putExtra(ERGEBNIS, text))
                finish()
            }
        } else runOnUiThread { hinweis.setText(R.string.qr_fremd) }
    }

    override fun onDestroy() {
        super.onDestroy()
        arbeiter.shutdown()
    }

    companion object {
        const val ERGEBNIS = "link"
        const val PRAEFIX = "https://gwand.bgg-home.de/connect"
    }
}
