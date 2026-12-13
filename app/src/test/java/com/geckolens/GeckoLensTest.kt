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
    fun balanceUsesExactMintsAndNeverCountsSkrTwice() {
        val status = SeekerStatus(2.0, true, true, 1.5, "Seeker Verified")
        val prices = WalletPrices(WalletMarket(50.0, null), WalletMarket(0.5, null))
        val holdings = listOf(
            Holding(SKR_MINT, "1500000", 6, "SKR", "LISTED", true, 0.5),
            Holding(USDC_MINT, "2500000", 6, "USDC", "LISTED", false, 1.0, change24h = 0.25),
            Holding(SOL_MINT, "1000000000", 9, "WSOL", "LISTED", false, 50.0),
        )
        val assets = walletAssets(status, prices, Sweep("owner", holdings, 3, false))
        assertEquals(listOf("SOL", "SKR", "USDC", "WSOL"), assets.map { it.symbol })
        assertTrue(assets[1].holding?.frozen == true)
        assertEquals(0.25, assets[2].change ?: 0.0, 1e-9)
        assertEquals(153.25, assets.sumOf { requireNotNull(it.value) }.toDouble(), 0.0)
    }

    @Test
    fun auditParsesHolderMapAndTechnicalContext() {
        val audit = parseAudit(JSONObject("""{
            "mint":"$SOL_MINT","symbol":"TEST","name":"Example","safetyScore":80,"riskLevel":"SAFE",
            "riskFactors":[],"authoritiesVerified":true,"ohlcv":[],"recentTrades":[],
            "topHolders":[{"address":"$USDC_MINT","amount":"100","pct":5.5}],
            "technical":{"trendPct":4.2,"volatilityPct":1.1,"support":9.0,"resistance":15.0,
                "rangePosition":83.3,"bias":"RISING","candles":24}
        }"""))
        assertEquals(listOf(HolderShare(USDC_MINT, "100", 5.5)), audit.holders)
        assertEquals("RISING", audit.technical?.bias)
        assertEquals(83.3, audit.technical?.rangePosition ?: 0.0, 1e-9)
    }

    @Test
    fun scaledToken2022BalancesUseTheUiAmount() {
        val spyx = Holding(USDC_MINT, "1000000", 6, "SPYx", "LISTED", false, 600.0, uiAmount = 1.05)
        val asset = walletAssets(null, null, Sweep("owner", listOf(spyx), 1, false)).single()
        assertEquals("1.05", asset.units)
        assertEquals(630.0, requireNotNull(asset.value).toDouble(), 1e-9)
        assertEquals("1", spyx.units)
    }

    @Test
    fun unavailableAndUnlistedBalancesAreNotWorthZero() {
        val spoof = Holding(USDC_MINT, "1000000", 6, "SKR", "DIFFERENT_MINT", false, 500.0)
        val assets = walletAssets(SeekerStatus(0.0, false, true, 1.5, "Standard"), null,
            Sweep("owner", listOf(spoof), 1, false))
        assertEquals(java.math.BigDecimal.ZERO, assets[0].value)
        assertNull(assets[1].value)
        assertNull(assets[2].value)
        assertTrue(walletAssets(null, null, null).isEmpty())
    }

    @Test
    fun profileMustMatchRequestedMintAndMissingDataIsNotZero() {
        val json = JSONObject("""{"mint":"$SOL_MINT","top10Pct":101,"domain":"example.org"}""")
        assertEquals(MintProfile(null, null, "example.org"), parseMintProfile(json, SOL_MINT))
        assertThrows(IllegalArgumentException::class.java) { parseMintProfile(json, USDC_MINT) }
    }

    @Test
    fun comparisonExcludesTheScannedMintAndKeepsDistinctListings() {
        val audit = parseAudit(JSONObject("""{
            "mint":"$SOL_MINT","symbol":"TEST","name":"Example","safetyScore":50,"riskLevel":"CAUTION",
            "riskFactors":[],"authoritiesVerified":false,"ohlcv":[],"recentTrades":[],
            "identity":{"status":"LISTED","matches":[
                {"mint":"$SOL_MINT","symbol":"TEST"},{"mint":"$USDC_MINT","symbol":"TEST","name":"Second"},
                {"mint":"$USDC_MINT","symbol":"TEST"},{"mint":"bad","symbol":"TEST"}]}
        }"""))
        assertEquals(listOf(MintMatch(USDC_MINT, "TEST", "Second")), audit.alternatives)
        assertTrue(audit.copy(matches = audit.matches.take(1)).alternatives.isEmpty())
        assertEquals(audit.alternatives, audit.copy(identity = "DIFFERENT_MINT").alternatives)
    }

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
