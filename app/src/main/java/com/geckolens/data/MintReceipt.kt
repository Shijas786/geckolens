package com.geckolens.data

import com.geckolens.util.parseMint
import java.time.Instant
import java.util.Base64

internal data class MintReceipt(val wallet: String, val mint: String, val time: Instant = Instant.now()) {
    init {
        require(listOf(wallet, mint).all { parseMint(it) == it })
    }

    val message = "GeckoLens mint receipt v1\nChain: solana:mainnet\nWallet: $wallet\nMint: $mint\nTime: $time\n" +
        "I checked this address. Not an endorsement or transaction authorization."

    fun fragment(signature: ByteArray): String {
        require(signature.size == 64)
        val encoder = Base64.getUrlEncoder().withoutPadding()
        return encoder.encodeToString(message.encodeToByteArray()) + "." + encoder.encodeToString(signature)
    }
}
