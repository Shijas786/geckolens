package com.geckolens

import com.geckolens.data.*
import com.geckolens.util.parseMint
import com.geckolens.util.solanaPayUri
import com.geckolens.util.sharedMint
import org.json.JSONException
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class GeckoLensTest {
    @Test
    fun shareSheetRequiresOneUnambiguousMint() {
        assertEquals(SOL_MINT, sharedMint("Check this: $SOL_MINT."))
        assertEquals(SOL_MINT, sharedMint("https://solscan.io/token/$SOL_MINT?ref=chat"))
        assertNull(sharedMint("Compare $SOL_MINT and 11111111111111111111111111111111"))
        assertNull(sharedMint("solana:$SOL_MINT?amount=2"))
    }
    @Test
    fun walletProofExtractsTheSignatureAndRejectsUnexpectedMessageBytes() {
        val message = "GeckoLens".encodeToByteArray()
        val signature = ByteArray(64) { it.toByte() }
        assertArrayEquals(signature, extractWalletSignature(message, message + signature))
        assertArrayEquals(signature, extractWalletSignature(message, signature))
        assertNull(extractWalletSignature(message, "Different".encodeToByteArray() + signature))
        assertNull(extractWalletSignature(message, ByteArray(0)))
    }

    @Test
    fun qrInputAcceptsMintsButDoesNotMistakePaymentRecipientForAMint() {
        assertEquals(SOL_MINT, parseMint("  $SOL_MINT  "))
        assertEquals(SOL_MINT, parseMint("solana:recipient?amount=2&spl-token=$SOL_MINT"))
        assertNull(parseMint("solana:recipient?spl-token=$SOL_MINT&spl-token=$USDC_MINT"))
        assertNull(parseMint("solana:$SOL_MINT?amount=2"))
        assertNull(parseMint("https://example.com/$SOL_MINT"))
        assertNull(parseMint(""))
        assertNull(parseMint("1".repeat(44)))
    }

    @Test
    fun quoteReviewNeverPresentsRawAmountsAsWholeTokens() {
        val quote = Quote(SOL_MINT, USDC_MINT, "10000000", "501000", "Jupiter", false, null)
        assertEquals("501000 base units", quote.outputLabel(null, "USDC"))
        assertEquals("0.501 USDC", quote.outputLabel(6, "USDC"))
    }

    @Test
    fun solanaPayRoundsToLamportsAndRejectsMissingOrInvalidInputs() {
        val recipient = "11111111111111111111111111111111"
        assertEquals("solana:$recipient?amount=0.333333333&label=GeckoLens&message=Payment%20request%3A%201%20EUR",
            solanaPayUri(recipient, "1", 3.0, "EUR"))
        assertNull(solanaPayUri("", "1", 3.0, "EUR"))
        assertNull(solanaPayUri(recipient, "-1", 3.0, "EUR"))
        assertNull(solanaPayUri(recipient, "1", Double.NaN, "EUR"))
    }

    @Test
    fun poolDecodingPreservesUnknownMarketValuesAndEmptyResults() {
        assertTrue(pools("[]").isEmpty())
        val pool = pools("""[{"poolAddress":"pool","mint":"$SOL_MINT","symbol":"SOL","priceUsd":42.5,"liquidityUsd":null,"buys24h":0}]""").single()
        assertEquals("SOL", pool.symbol)
        assertEquals(42.5, pool.price)
        assertEquals(0, pool.buys)
        assertNull(pool.liquidity)
        assertThrows(JSONException::class.java) { pools("{}") }
    }

    @Test
    fun logosUseOnlyTheCurrentMintAndSupportedImageHosts() {
        val image = "https://assets.geckoterminal.com/example"
        fun pool(url: String) = pools("""[{"poolAddress":"pool","mint":"$SOL_MINT","symbol":"SOL","imageUrl":"$url"}]""").single()
        assertEquals(image, pool(image).imageUrl)
        assertNull(pool("https://assets.geckoterminal.com.example.com/a").imageUrl)
        assertNull(pool("http://assets.geckoterminal.com/a").imageUrl)
        assertNull(pool("file:///image.png").imageUrl)
    }

    @Test
    fun alertsDoNotTreatUnknownPricesAsZero() {
        val audit = parseAudit(JSONObject("""{
            "mint":"BonkUg9t46HnxF4erZzmnB4Ae6oEcDS4V66zqUoUhwWY","symbol":"BONK","name":"Bonk","priceUsd":100,
            "liquidityUsd":50,"safetyScore":74,"riskLevel":"CAUTION","riskFactors":[],
            "authoritiesVerified":false,"ohlcv":[],"recentTrades":[],
            "identity":{"status":"DIFFERENT_MINT","stale":true,"matches":[{"mint":"DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263","symbol":"BONK"}]}
        }"""))
        val alert = PriceAlert(audit.mint, audit.symbol, 100.0, AlertMetric.PRICE_ABOVE)
        assertEquals(RiskLevel.CAUTION, audit.risk)
        assertEquals("DIFFERENT_MINT", audit.identity)
        assertTrue(audit.registryStale)
        val pool = pools("""[{"poolAddress":"pool","mint":"$SOL_MINT","liquidityUsd":50}]""").single()
        val verified = audit.copy(topPool = pool,
            authoritiesVerified = true, freezeAuthority = SOL_MINT)
        val watch = verified.watchAlert()!!
        assertFalse(matchesAlert(watch, verified))
        assertFalse(matchesAlert(watch, verified.copy(liquidity = null, authoritiesVerified = false)))
        val missing = verified.copy(topPool = pool.copy(liquidity = null))
        val drop = verified.copy(topPool = pool.copy(liquidity = 40.0))
        assertFalse(matchesAlert(missing.watchAlert()!!, drop))
        assertFalse(matchesAlert(watch, missing.copy(liquidity = 25.0)))
        assertFalse(matchesAlert(watch, drop.copy(source = "Other feed")))
        assertFalse(matchesAlert(watch, verified.copy(liquidity = 39.0, topPool = null)))
        assertFalse(matchesAlert(watch, drop.copy(stale = true)))
        assertTrue(matchesAlert(watch, drop))
        assertEquals(listOf("Freeze authority changed"), watch.changes(verified.copy(freezeAuthority = null)))
        assertNull(verified.copy(stale = true).watchAlert())
        assertEquals("DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263", audit.matches.single().mint)
        assertFalse(matchesAlert(alert, audit.copy(stale = true)))
        assertNull(audit.topHolders)
        assertTrue(matchesAlert(alert, audit))
        assertFalse(matchesAlert(alert, audit.copy(price = null)))
        assertFalse(matchesAlert(alert.copy(target = 101.0), audit))
        assertTrue(matchesAlert(alert.copy(metric = AlertMetric.LIQUIDITY_BELOW), audit))
    }
}
