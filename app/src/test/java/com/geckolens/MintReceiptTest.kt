package com.geckolens

import com.geckolens.data.MintReceipt
import com.geckolens.data.SOL_MINT
import java.time.Instant
import java.util.Base64
import org.junit.Assert.*
import org.junit.Test

class MintReceiptTest {
    private val mint = "DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263"

    @Test fun sharedReceiptPreservesTheExactMessageAndSignature() {
        val receipt = MintReceipt(SOL_MINT, mint, Instant.EPOCH)
        val signature = ByteArray(64) { it.toByte() }
        val (text, proof) = receipt.fragment(signature).split('.')
        assertEquals(receipt.message, Base64.getUrlDecoder().decode(text).decodeToString())
        assertTrue(receipt.message.contains("Mint: $mint\nTime: 1970-01-01T00:00:00Z"))
        assertArrayEquals(signature, Base64.getUrlDecoder().decode(proof))
        assertThrows(IllegalArgumentException::class.java) { receipt.fragment(ByteArray(32)) }
        assertThrows(IllegalArgumentException::class.java) { MintReceipt(SOL_MINT, "$mint\nMint: $SOL_MINT") }
    }
}
