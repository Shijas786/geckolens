package com.geckolens.util

import android.graphics.Bitmap
import android.graphics.Color
import com.funkatronics.encoders.Base58
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import java.math.BigDecimal
import java.math.RoundingMode
import java.net.URI
import java.net.URLEncoder

object QrGenerator {
    fun render(uri: String, size: Int = 512): Bitmap {
        val matrix = QRCodeWriter().encode(uri, BarcodeFormat.QR_CODE, size, size)
        val pixels = IntArray(matrix.width * matrix.height) { index ->
            if (matrix[index % matrix.width, index / matrix.width]) Color.BLACK else Color.WHITE
        }
        return Bitmap.createBitmap(pixels, matrix.width, matrix.height, Bitmap.Config.ARGB_8888)
    }
}

internal fun parseMint(value: String): String? {
    val input = value.trim()
    val candidate = if (input.startsWith("solana:", ignoreCase = true)) {
        val uri = runCatching { URI(input) }.getOrNull() ?: return null
        uri.rawSchemeSpecificPart.substringAfter('?', "").split('&')
            .firstOrNull { it.startsWith("spl-token=") }?.substringAfter('=') ?: return null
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
