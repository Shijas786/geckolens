package com.geckolens.data

const val SOL_MINT = "So11111111111111111111111111111111111111112"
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
)
data class FiatRates(val solana: Map<String, Double>, val usdc: Map<String, Double>)
data class SeekerStatus(val solBalance: Double, val hasSgt: Boolean, val hasSkr: Boolean, val skrBalance: Double, val tier: String)
data class PriceAlert(val mint: String, val symbol: String, val target: Double, val metric: AlertMetric, val triggered: Boolean = false)
enum class AlertMetric(val label: String) { PRICE_ABOVE("Price ≥"), LIQUIDITY_BELOW("Liquidity ≤") }

sealed interface Load<out T> {
    data object Idle : Load<Nothing>
    data object Loading : Load<Nothing>
    data class Ready<T>(val data: T) : Load<T>
    data class Error(val message: String) : Load<Nothing>
}
