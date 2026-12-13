package com.geckolens.data

import com.geckolens.BuildConfig
import com.geckolens.util.parseMint
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

class GeckoLensApi(
    private val baseUrl: String = BuildConfig.PROXY_BASE_URL,
    private val connectTimeoutMs: Int = 5_000,
    private val readTimeoutMs: Int = 22_000,
) {
    suspend fun health() = JSONObject(get("/health")).getBoolean("ok")
    suspend fun trending() = feed("trending")
    suspend fun mintProfile(mint: String) = parseMintProfile(JSONObject(get("mint-profile/${encode(mint)}")), mint)
    suspend fun newPools() = feed("new-pools")
    suspend fun search(query: String) = feed("search?q=${encode(query)}")
    private suspend fun feed(path: String): List<Pool> {
        var stale = false
        val results = pools(get(path) { stale = true })
        return if (stale) results.map { it.copy(stale = true) } else results
    }
    suspend fun rwa() = JSONArray(get("rwa")).objects {
        Rwa(getString("mint"), getString("symbol"), getString("name"), getString("category"),
            number("priceUsd"), number("referencePriceUsd"), number("spreadPct"), number("priceChange24h"), number("liquidityUsd"),
            text("source") ?: "CoinGecko", logoUrl())
    }
    suspend fun audit(mint: String): Audit {
        var stale = false
        val body = get("token/${encode(mint)}") { stale = true }
        return parseAudit(JSONObject(body)).also { require(it.mint == mint) }.copy(stale = stale)
    }
    suspend fun sweep(address: String) = JSONObject(get("wallet/${encode(address)}/sweep")).run {
        require(getString("owner") == address)
        Sweep(address, getJSONArray("holdings").objects {
            Holding(getString("mint"), getString("amount"), getInt("decimals"), getString("symbol"),
                getString("status"), getBoolean("frozen"), number("priceUsd")?.takeIf { it > 0 }, logoUrl(), number("uiAmount"),
                change24h = number("priceChange24h"))
        }, getInt("total"), optBoolean("stale"))
    }
    suspend fun quote(input: String, output: String, amount: String) =
        JSONObject(get("quote?inputMint=${encode(input)}&outputMint=${encode(output)}&amount=${encode(amount)}")).run {
            require(getString("inputMint") == input && getString("outputMint") == output &&
                getString("inAmount") == amount && getString("outAmount").toULong() > 0uL)
            Quote(getString("inputMint"), getString("outputMint"), getString("inAmount"), getString("outAmount"),
                getString("source"), getBoolean("isEstimate"), number("priceImpactPct"))
        }
    suspend fun fiatRates() = JSONObject(get("fiat-rates")).run {
        FiatRates(getJSONObject("solana").currencies(), getJSONObject("usd-coin").currencies())
    }
    suspend fun walletPrices() = JSONObject(get("wallet-prices")).run {
        fun market(key: String) = optJSONObject(key)?.run {
            number("price")?.takeIf { it > 0 }?.let { WalletMarket(it, number("change")) }
        }
        WalletPrices(market("sol"), market("skr"))
    }
    suspend fun seeker(address: String) = JSONObject(get("wallet/${encode(address)}/seeker")).run {
        SeekerStatus(getDouble("solBalance"), getBoolean("hasSeekerGenesisToken"),
            getBoolean("hasSkrToken"), getDouble("skrBalance"), getString("seekerTier"))
    }

    private suspend fun get(path: String, onStale: (() -> Unit)? = null): String = withContext(Dispatchers.IO) {
        val suffix = if (path.startsWith('/')) path else "/api/solana/$path"
        val connection = URI.create(baseUrl.trimEnd('/') + suffix).toURL().openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = connectTimeoutMs
            connection.readTimeout = readTimeoutMs
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("Accept", "application/json")
            val status = connection.responseCode
            if (status !in 200..299) {
                val body = connection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                throw IOException(runCatching { JSONObject(body).getString("error") }.getOrDefault("GeckoLens API unavailable ($status)."))
            }
            if (connection.getHeaderField("X-Geckolens-Cache") == "STALE") {
                if (onStale == null) throw IOException("Feed delayed. Try refreshing in a moment.")
                onStale()
            }
            connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    private fun encode(value: String) = URLEncoder.encode(value, Charsets.UTF_8.name())
}

internal fun pools(json: String) = JSONArray(json).objects { parsePool(this) }

internal fun parseMintProfile(json: JSONObject, expected: String): MintProfile = with(json) {
    require(getString("mint") == expected)
    MintProfile(number("holders")?.takeIf { it >= 0 && it % 1 == 0.0 }?.toLong(),
        number("top10Pct")?.takeIf { it in 0.0..100.0 }, text("domain"))
}

private fun parsePool(json: JSONObject, mint: String? = null) = with(json) {
    Pool(getString("poolAddress"), mint ?: text("mint").orEmpty(), text("symbol") ?: "Unknown", text("name") ?: "Unknown pool",
        number("priceUsd"), number("priceChange24h"), number("liquidityUsd"), number("volume24h"),
        number("buys24h")?.toInt(), number("sells24h")?.toInt(), text("poolCreatedAt"), text("dexName"),
        text("source") ?: "CoinGecko", imageUrl = logoUrl())
}

private val logoHosts = setOf(
    "assets.geckoterminal.com", "coin-images.coingecko.com", "assets.coingecko.com",
    "cdn.dexscreener.com", "dd.dexscreener.com", "img.jup.ag", "static.jup.ag",
)

private fun JSONObject.logoUrl() = text("imageUrl")?.takeIf { url ->
    val uri = runCatching { URI(url) }.getOrNull()
    uri?.scheme == "https" && uri.rawAuthority in logoHosts && !uri.path.orEmpty().contains("missing.png")
}

internal fun parseAudit(json: JSONObject) = with(json) {
    val mint = getString("mint")
    val identity = optJSONObject("identity")
    Audit(
        mint, getString("symbol"), getString("name"), number("priceUsd"), number("priceChange24h"),
        number("liquidityUsd"), getInt("safetyScore"), RiskLevel.valueOf(getString("riskLevel")),
        getJSONArray("riskFactors").let { values -> List(values.length(), values::getString) },
        text("mintAuthority"), text("freezeAuthority"), getBoolean("authoritiesVerified"), number("top10HolderPct"),
        getJSONArray("ohlcv").objects {
            Candle(getLong("timestamp"), getDouble("open"), getDouble("high"), getDouble("low"), getDouble("close"), getDouble("volume"))
        },
        getJSONArray("recentTrades").objects {
            Trade(getString("kind"), text("timestamp"), number("priceUsd"), number("volumeUsd"))
        },
        optJSONArray("topPools")?.optJSONObject(0)?.let { parsePool(it, mint) }, number("decimals")?.toInt(),
        identity?.text("status"), identity?.optJSONArray("matches")?.objects {
            MintMatch(getString("mint"), getString("symbol"), text("name"))
        }.orEmpty().filter { parseMint(it.mint) == it.mint }, text("source") ?: "CoinGecko", text("checksSource") ?: "Solana RPC",
        registryStale = identity?.optBoolean("stale") == true,
        imageUrl = logoUrl(),
        holders = optJSONArray("topHolders")?.objects {
            HolderShare(text("address"), text("amount"), optDouble("pct").takeIf { it.isFinite() && it >= 0 } ?: 0.0)
        }.orEmpty().filter { it.pct > 0 },
        technical = optJSONObject("technical")?.let { technical ->
            Technical(technical.getDouble("trendPct"), technical.getDouble("volatilityPct"),
                technical.getDouble("support"), technical.getDouble("resistance"), technical.getDouble("rangePosition"),
                technical.optString("bias", "FLAT"), technical.optInt("candles"))
        },
    )
}

internal fun JSONObject.text(key: String) = if (isNull(key)) null else optString(key)
internal fun JSONObject.number(key: String) = optDouble(key).takeIf(Double::isFinite)
internal fun <T> JSONArray.objects(parse: JSONObject.() -> T) = List(length()) { getJSONObject(it).parse() }

private fun JSONObject.currencies() = listOf("usd", "eur", "inr", "gbp", "jpy").mapNotNull { code ->
    number(code)?.takeIf { it > 0 }?.let { code to it }
}.toMap()
