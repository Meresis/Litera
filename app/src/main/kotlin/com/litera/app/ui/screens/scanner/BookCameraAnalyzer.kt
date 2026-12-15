package com.litera.app.ui.screens.scanner

import android.annotation.SuppressLint
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.litera.app.domain.util.IsbnUtils
import java.util.concurrent.atomic.AtomicBoolean

class BookCameraAnalyzer(
    private val onIsbnDetected: (isbn: String, viaOcr: Boolean) -> Unit
) : ImageAnalysis.Analyzer {

    private val barcodeScanner = BarcodeScanning.getClient(
        BarcodeScannerOptions.Builder()
            .setBarcodeFormats(
                Barcode.FORMAT_EAN_13,
                Barcode.FORMAT_EAN_8,
                Barcode.FORMAT_UPC_A
            )
            .build()
    )

    private val textRecognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    private val isProcessing = AtomicBoolean(false)

    @Volatile
    private var lastDetectedIsbn: String? = null

    @Volatile
    private var lastDetectedTime: Long = 0L

    @SuppressLint("UnsafeOptInUsageError")
    override fun analyze(imageProxy: ImageProxy) {
        val mediaImage = imageProxy.image
        if (mediaImage == null || !isProcessing.compareAndSet(false, true)) {
            imageProxy.close()
            return
        }

        val inputImage = InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)
        val barcodeTask = barcodeScanner.process(inputImage)
        val ocrTask = textRecognizer.process(inputImage)

        Tasks.whenAllComplete(barcodeTask, ocrTask)
            .addOnCompleteListener {
                try {
                    var detected: Pair<String, Boolean>? = null

                    if (barcodeTask.isSuccessful) {
                        val barcodes = barcodeTask.result.orEmpty()
                        for (barcode in barcodes) {
                            val raw = barcode.rawValue ?: continue
                            val clean = IsbnUtils.normalizeToIsbn13(raw)
                            if (clean != null) {
                                detected = clean to false
                                break
                            }
                        }
                    }

                    if (detected == null && ocrTask.isSuccessful) {
                        val rawText = ocrTask.result?.text.orEmpty()
                        val ocrIsbns = IsbnUtils.extractValidIsbnsFromText(rawText)
                        val firstOcr = ocrIsbns.firstOrNull()
                        if (firstOcr != null) {
                            detected = firstOcr to true
                        }
                    }

                    if (detected != null) {
                        val now = System.currentTimeMillis()
                        val (isbn, viaOcr) = detected
                        if (isbn != lastDetectedIsbn || (now - lastDetectedTime) > 3000L) {
                            lastDetectedIsbn = isbn
                            lastDetectedTime = now
                            onIsbnDetected(isbn, viaOcr)
                        }
                    }
                } finally {
                    isProcessing.set(false)
                    imageProxy.close()
                }
            }
    }

    fun close() {
        runCatching { barcodeScanner.close() }
        runCatching { textRecognizer.close() }
    }
}
