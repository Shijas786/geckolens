package com.geckolens.data

const val SOL_MINT = "So11111111111111111111111111111111111111112"
const val SKR_MINT = "SKRbvo6Gf7GondiT3BbTfuRDPqLWei4j2Qy2NPGZhW3"
const val USDC_MINT = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v"
const val ATTRIBUTION = "Powered by CoinGecko API"

enum class RiskLevel(val label: String) {
    SAFE("Safe"), CAUTION("Caution"), HIGH_RISK("High risk")
}

data class Pool(
    val address: String, val mint: String, val symbol: String, val name: String,
    val price: Double?, val change: Double?, val liquidity: Double?, val volume: Double?,
    val buys: Int?, val sells: Int?, val createdAt: String?, val dex: String?,
    val source: String = "CoinGecko",
    val stale: Boolean = false,
    val imageUrl: String? = null,
)

data class Rwa(
    val mint: String, val symbol: String, val name: String, val category: String,
    val price: Double?, val reference: Double?, val spread: Double?, val change: Double?, val liquidity: Double?,
    val source: String = "CoinGecko",
    val imageUrl: String? = null,
)

data class Candle(val timestamp: Long, val open: Double, val high: Double, val low: Double, val close: Double, val volume: Double)
data class Trade(val kind: String, val timestamp: String?, val price: Double?, val volume: Double?)
data class MintMatch(val mint: String, val symbol: String, val name: String? = null)
data class MintProfile(val holders: Long?, val top10Pct: Double?, val domain: String?)
data class HolderShare(val address: String?, val amount: String?, val pct: Double)
data class Technical(
    val trendPct: Double, val volatilityPct: Double, val support: Double, val resistance: Double,
    val rangePosition: Double, val bias: String, val candles: Int,
)
data class Audit(
    val mint: String, val symbol: String, val name: String, val price: Double?, val change: Double?,
    val liquidity: Double?, val score: Int, val risk: RiskLevel, val factors: List<String>,
    val mintAuthority: String?, val freezeAuthority: String?, val authoritiesVerified: Boolean,
    val topHolders: Double?, val candles: List<Candle>, val trades: List<Trade>,
    val topPool: Pool?, val decimals: Int?,
    val identity: String?, val matches: List<MintMatch>, val source: String, val checksSource: String,
    val stale: Boolean = false,
    val registryStale: Boolean = false,
    val imageUrl: String? = null,
    val holders: List<HolderShare> = emptyList(),
    val technical: Technical? = null,
)
val Audit.alternatives get() = matches.filter { it.mint != mint }.distinctBy { it.mint }

data class Quote(
    val inputMint: String, val outputMint: String, val inAmount: String, val outAmount: String,
    val source: String, val isEstimate: Boolean, val priceImpactPct: Double?,
) {
    fun outputLabel(decimals: Int?, symbol: String): String {
        if (decimals == null) return "$outAmount base units"
        val units = outAmount.toBigDecimal().movePointLeft(decimals).stripTrailingZeros().toPlainString()
        return "$units $symbol"
    }
}
data class FiatRates(val solana: Map<String, Double>, val usdc: Map<String, Double>)
data class SeekerStatus(val solBalance: Double, val hasSgt: Boolean, val hasSkr: Boolean, val skrBalance: Double, val tier: String)
data class WalletMarket(val price: Double, val change: Double?)
data class WalletPrices(val sol: WalletMarket?, val skr: WalletMarket?)
data class Holding(val mint: String, val amount: String, val decimals: Int, val symbol: String,
                   val status: String, val frozen: Boolean, val priceUsd: Double? = null, val imageUrl: String? = null,
                   val uiAmount: Double? = null, val change24h: Double? = null) {
    val units get() = amount.toBigDecimal().movePointLeft(decimals).stripTrailingZeros().toPlainString()
    val displayUnits get() = uiAmount?.takeIf { it.isFinite() && it > 0 }?.toBigDecimal()?.stripTrailingZeros()?.toPlainString() ?: units
}
data class Sweep(val owner: String, val holdings: List<Holding>, val total: Int, val stale: Boolean)

data class WalletAsset(
    val mint: String, val symbol: String, val units: String, val price: Double?, val change: Double?,
    val image: String?, val holding: Holding? = null,
) {
    val value = when {
        units.toBigDecimal().signum() == 0 -> java.math.BigDecimal.ZERO
        price != null && price.isFinite() && price > 0 -> units.toBigDecimal() * price.toBigDecimal()
        else -> null
    }
}

internal fun walletAssets(status: SeekerStatus?, prices: WalletPrices?, sweep: Sweep?) = buildList {
    val tokens = sweep?.holdings.orEmpty()
    if (status != null) {
        add(WalletAsset(SOL_MINT, "SOL", status.solBalance.toBigDecimal().stripTrailingZeros().toPlainString(),
            prices?.sol?.price, prices?.sol?.change, "https://assets.coingecko.com/coins/images/21629/small/solana.jpg"))
        val skr = tokens.find { it.mint == SKR_MINT }
        add(WalletAsset(SKR_MINT, "SKR", skr?.displayUnits ?: status.skrBalance.toBigDecimal().stripTrailingZeros().toPlainString(),
            prices?.skr?.price ?: skr?.priceUsd, prices?.skr?.change ?: skr?.change24h,
            "https://assets.coingecko.com/coins/images/70974/small/seeker-logo.jpg", skr))
    }
    for (token in tokens) {
        if (status != null && token.mint == SKR_MINT) continue
        add(WalletAsset(token.mint, token.symbol, token.displayUnits, token.priceUsd?.takeIf { token.status == "LISTED" },
            token.change24h, token.imageUrl, token))
    }
}
data class PriceAlert(
    val mint: String, val symbol: String, val target: Double, val metric: AlertMetric, val triggered: Boolean = false,
    val permissions: String? = null, val pool: String? = null, val source: String? = null,
)
enum class AlertMetric(val label: String) { PRICE_ABOVE("Price ≥"), LIQUIDITY_BELOW("Liquidity ≤"), WATCH("Mint Watch") }

val Audit.permissions get() = if (authoritiesVerified) "${mintAuthority ?: "-"}:${freezeAuthority ?: "-"}" else null

fun Audit.watchAlert(): PriceAlert? {
    if (stale) return null
    val baseline = topPool?.liquidity?.takeIf { it > 0 } ?: 0.0
    if (baseline == 0.0 && permissions == null) return null
    return PriceAlert(mint, symbol, baseline, AlertMetric.WATCH, permissions = permissions,
        pool = topPool?.address, source = source)
}

fun PriceAlert.changes(audit: Audit) = buildList {
    if (mint != audit.mint || audit.stale || metric != AlertMetric.WATCH) return@buildList
    if (permissions != null && audit.permissions != null) {
        if (permissions.substringBefore(':') != audit.permissions?.substringBefore(':')) add("Mint authority changed")
        if (permissions.substringAfter(':') != audit.permissions?.substringAfter(':')) add("Freeze authority changed")
    }
    val reserve = audit.topPool?.liquidity
    if (target > 0 && pool != null && pool == audit.topPool?.address && source == audit.source &&
        reserve != null && reserve <= target * .8) {
        add("Liquidity down ${((1 - reserve / target) * 100).toInt().coerceAtLeast(20)}%")
    }
}

sealed interface Load<out T> {
    data object Idle : Load<Nothing>
    data object Loading : Load<Nothing>
    data class Ready<T>(val data: T) : Load<T>
    data class Error(val message: String) : Load<Nothing>
}
