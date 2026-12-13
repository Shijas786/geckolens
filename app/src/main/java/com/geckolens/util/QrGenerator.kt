package com.geckolens.util

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.content.ContentResolver
import android.net.Uri
import android.graphics.Color
import com.funkatronics.encoders.Base58
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.google.zxing.qrcode.QRCodeWriter
import java.math.BigDecimal
import java.math.RoundingMode
import java.net.URI
import java.net.URLEncoder

object QrGenerator {
    suspend fun readMint(resolver: ContentResolver, uri: Uri): String? = withContext(Dispatchers.IO) {
        if (uri.scheme != ContentResolver.SCHEME_CONTENT) return@withContext null
        runCatching {
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            val longest = maxOf(options.outWidth, options.outHeight)
            require(longest in 1..65536)
            options.inJustDecodeBounds = false
            options.inSampleSize = 1
            while (longest / options.inSampleSize > 2048) options.inSampleSize *= 2
            val bitmap = requireNotNull(resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) })
            val w = bitmap.width
            val h = bitmap.height
            val pixels = IntArray(w * h)
            bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
            bitmap.recycle()
            val source = RGBLuminanceSource(w, h, pixels)
            parseMint(QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source))).text)
        }.getOrNull()
    }

    fun render(uri: String, size: Int = 512): Bitmap {
        val matrix = QRCodeWriter().encode(uri, BarcodeFormat.QR_CODE, size, size)
        val pixels = IntArray(matrix.width * matrix.height) { index ->
            if (matrix[index % matrix.width, index / matrix.width]) Color.BLACK else Color.WHITE
        }
        return Bitmap.createBitmap(pixels, matrix.width, matrix.height, Bitmap.Config.ARGB_8888)
    }
}

internal fun sharedMint(value: String): String? {
    if (value.length > 4096) return null
    return value.split(Regex("\\s+")).mapNotNull { word ->
        val text = word.trim('(', ')', ',', '.', ':')
        parseMint(text) ?: if (text.startsWith("https://solscan.io/token/")) {
            parseMint(text.substringAfter("/token/").substringBefore('?'))
        } else null
    }.distinct().singleOrNull()
}

internal fun parseMint(value: String): String? {
    val input = value.trim()
    val candidate = if (input.startsWith("solana:", ignoreCase = true)) {
        val uri = runCatching { URI(input) }.getOrNull() ?: return null
        uri.rawSchemeSpecificPart.substringAfter('?', "").split('&')
            .singleOrNull { it.startsWith("spl-token=") }?.substringAfter('=') ?: return null
    } else input
    return candidate.takeIf {
        it.matches(Regex("[1-9A-HJ-NP-Za-km-z]{32,44}")) &&
            runCatching { Base58.decode(it).size == 32 }.getOrDefault(false)
    }
}

internal fun solanaPayUri(recipient: String, fiat: String, rate: Double, currency: String): String? {
    if (parseMint(recipient) != recipient || !rate.isFinite() || rate <= 0) return null
    val amount = fiat.trim().takeIf { it.matches(Regex("[0-9]{1,10}(\\.[0-9]{1,4})?")) }
        ?.toBigDecimalOrNull() ?: return null
    val sol = amount.divide(BigDecimal.valueOf(rate), 9, RoundingMode.DOWN)
    if (sol.signum() <= 0) return null
    val message = URLEncoder.encode("Payment request: $fiat $currency", "UTF-8").replace("+", "%20")
    return "solana:$recipient?amount=${sol.stripTrailingZeros().toPlainString()}&label=GeckoLens&message=$message"
}
