package com.geckolens.data

const val SOL_MINT = "So11111111111111111111111111111111111111112"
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
data class MintMatch(val mint: String, val symbol: String)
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
)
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
data class Holding(val mint: String, val amount: String, val decimals: Int, val symbol: String,
                   val status: String, val frozen: Boolean) {
    val units get() = amount.toBigDecimal().movePointLeft(decimals).stripTrailingZeros().toPlainString()
}
data class Sweep(val owner: String, val holdings: List<Holding>, val total: Int, val stale: Boolean)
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
