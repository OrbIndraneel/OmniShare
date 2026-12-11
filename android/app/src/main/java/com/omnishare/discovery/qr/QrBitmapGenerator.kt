package com.omnishare.discovery.qr

import android.graphics.Bitmap
import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

data class QrMatrix(
    val width: Int,
    val height: Int,
    val darkModules: BooleanArray
) {
    fun isDark(x: Int, y: Int): Boolean = darkModules[y * width + x]
}

object QrBitmapGenerator {

    fun generateMatrix(content: String, sizePx: Int = 512): QrMatrix {
        require(content.isNotBlank()) { "QR content cannot be blank" }
        val hints = mapOf(
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
            EncodeHintType.MARGIN to 1,
            EncodeHintType.CHARACTER_SET to "UTF-8"
        )
        val bitMatrix = QRCodeWriter().encode(
            content,
            BarcodeFormat.QR_CODE,
            sizePx,
            sizePx,
            hints
        )
        val w = bitMatrix.width
        val h = bitMatrix.height
        val modules = BooleanArray(w * h)
        for (y in 0 until h) {
            val rowOffset = y * w
            for (x in 0 until w) {
                modules[rowOffset + x] = bitMatrix.get(x, y)
            }
        }
        return QrMatrix(width = w, height = h, darkModules = modules)
    }

    fun generateBitmap(content: String, sizePx: Int = 512): Bitmap {
        val matrix = generateMatrix(content, sizePx)
        val pixels = IntArray(matrix.width * matrix.height) { idx ->
            if (matrix.darkModules[idx]) Color.BLACK else Color.WHITE
        }
        return Bitmap.createBitmap(
            pixels,
            matrix.width,
            matrix.height,
            Bitmap.Config.ARGB_8888
        )
    }
}
