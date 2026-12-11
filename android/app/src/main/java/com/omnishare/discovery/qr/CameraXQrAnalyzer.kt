package com.omnishare.discovery.qr

import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer

/**
 * CameraX [ImageAnalysis.Analyzer] decoding QR frames locally using ZXing Y-plane luminance.
 */
class CameraXQrAnalyzer(
    private val onQrDecoded: (String) -> Unit
) : ImageAnalysis.Analyzer {

    private val reader = MultiFormatReader().apply {
        setHints(
            mapOf(
                DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
                DecodeHintType.TRY_HARDER to true
            )
        )
    }

    @Volatile
    private var lastDecodedText: String? = null

    @Volatile
    private var lastDecodedAtMs: Long = 0L

    override fun analyze(image: ImageProxy) {
        try {
            if (image.planes.isEmpty()) return
            val yPlane = image.planes[0]
            val buffer = yPlane.buffer
            val rowStride = yPlane.rowStride
            val width = image.width
            val height = image.height

            val luminance = ByteArray(width * height)
            if (rowStride == width) {
                buffer.rewind()
                buffer.get(luminance, 0, luminance.size)
            } else {
                val rowData = ByteArray(rowStride)
                buffer.rewind()
                for (row in 0 until height) {
                    val remaining = buffer.remaining()
                    val toRead = minOf(rowStride, remaining)
                    buffer.get(rowData, 0, toRead)
                    System.arraycopy(rowData, 0, luminance, row * width, minOf(width, toRead))
                }
            }

            val source = PlanarYUVLuminanceSource(
                luminance,
                width,
                height,
                0,
                0,
                width,
                height,
                false
            )
            val bitmap = BinaryBitmap(HybridBinarizer(source))
            val result = runCatching { reader.decodeWithState(bitmap) }.getOrNull()
            if (result != null && result.text.isNotBlank()) {
                val now = System.currentTimeMillis()
                if (result.text != lastDecodedText || now - lastDecodedAtMs > 1_500L) {
                    lastDecodedText = result.text
                    lastDecodedAtMs = now
                    onQrDecoded(result.text)
                }
            }
        } finally {
            reader.reset()
            image.close()
        }
    }
}
