package com.geckolens

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import com.funkatronics.encoders.Base58
import com.geckolens.data.*
import com.geckolens.util.AlertNotifier
import com.geckolens.util.FeedbackEngine
import com.geckolens.util.parseMint
import com.geckolens.widget.GeckoLensWidgetProvider
import com.solanamobile.seekerconnect.DappIdentity
import com.solanamobile.seekerconnect.SeekerConnect
import com.solanamobile.seekerconnect.SeekerConnectConfig
import com.solanamobile.seekerconnect.SeekerConnectException
import com.solanamobile.seekerconnect.android.MwaSeekerLink
import com.solanamobile.seekerconnect.android.SharedPreferencesAuthorizationCache
import com.solanamobile.seekerconnect.compose.SeekerConnectDialogState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

data class WalletUiState(
    val address: String? = null,
    val isLoading: Boolean = false,
    val message: String? = null,
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    val dialogs = SeekerConnectDialogState()

    private val seekerConnect = SeekerConnect(
        SeekerConnectConfig(
            identity = DappIdentity("GeckoLens", BuildConfig.PROXY_BASE_URL, "icon.png"),
            chain = "solana:mainnet",
        ),
        MwaSeekerLink(application),
        SharedPreferencesAuthorizationCache(application),
        dialogs,
    )

    private val _uiState = MutableStateFlow(WalletUiState())
    val uiState: StateFlow<WalletUiState> = _uiState.asStateFlow()
    private val api = GeckoLensApi()
    private val _trending = MutableStateFlow<Load<List<Pool>>>(Load.Idle)
    private val _newPools = MutableStateFlow<Load<List<Pool>>>(Load.Idle)
    private val _search = MutableStateFlow<Load<List<Pool>>>(Load.Idle)
    private val _rwa = MutableStateFlow<Load<List<Rwa>>>(Load.Idle)
    private val _audit = MutableStateFlow<Load<Audit>>(Load.Idle)
    private val _quote = MutableStateFlow<Load<Quote>>(Load.Idle)
    private val _fiat = MutableStateFlow<Load<FiatRates>>(Load.Idle)
    private val _seeker = MutableStateFlow<Load<SeekerStatus>>(Load.Idle)
    private val prefs = application.getSharedPreferences("geckolens_alerts", Application.MODE_PRIVATE)
    private val hunterPrefs = application.getSharedPreferences("geckolens_hunter", Application.MODE_PRIVATE)
    private val _hunter = MutableStateFlow(HunterProgress(
        xp = hunterPrefs.getInt("hunterXp", 0),
        scannedCount = hunterPrefs.getInt("scannedCount", 0),
    ))
    internal val hunter = _hunter.asStateFlow()
    private val _alerts = MutableStateFlow(readAlerts())
    private val _pinned = MutableStateFlow(GeckoLensWidgetProvider.pinnedMint(application))
    val trending = _trending.asStateFlow()
    val newPools = _newPools.asStateFlow()
    val search = _search.asStateFlow()
    val rwa = _rwa.asStateFlow()
    val audit = _audit.asStateFlow()
    val quote = _quote.asStateFlow()
    val fiat = _fiat.asStateFlow()
    val seeker = _seeker.asStateFlow()
    val alerts = _alerts.asStateFlow()
    val pinned = _pinned.asStateFlow()
    private var searchJob: Job? = null
    private var auditJob: Job? = null
    private var quoteJob: Job? = null
    private var seekerJob: Job? = null
    private var alertJob: Job? = null
    private var activeMint: String? = null

    init {
        seekerConnect.authorization
            .onEach { authorization ->
                val address = authorization?.accounts?.firstOrNull()?.address
                _uiState.update { it.copy(address = address) }
                refreshSeeker(address)
            }
            .launchIn(viewModelScope)
        viewModelScope.launch { perform { seekerConnect.restore(); null } }
        loadPools()
    }

    fun connect(host: ComponentActivity) = host.lifecycleScope.launch {
        perform { seekerConnect.connect(host); null }
    }

    fun signMessage(host: ComponentActivity, message: String) = host.lifecycleScope.launch {
        val address = _uiState.value.address ?: return@launch
        perform {
            val payload = message.encodeToByteArray()
            val signed = seekerConnect.signMessages(host, listOf(address), listOf(payload)).single()
            val signature = extractWalletSignature(payload, signed)
                ?: return@perform "Failed: Wallet returned an invalid signed message."
            earn(HunterReward.WALLET_SIGN)
            FeedbackEngine.play(getApplication(), FeedbackEngine.Cue.SUCCESS)
            "Signature: ${Base58.encodeToString(signature)}"
        }
    }

    fun disconnect() = viewModelScope.launch {
        perform { seekerConnect.disconnect(); null }
    }

    fun loadPools(new: Boolean = false) {
        if (new) load(_newPools, api::newPools) else load(_trending, api::trending)
    }

    fun loadRwa() = load(_rwa, api::rwa)
    fun loadFiat() = load(_fiat, api::fiatRates)

    fun search(query: String) {
        searchJob?.cancel()
        if (query.isBlank()) {
            _search.value = Load.Idle
            return
        }
        searchJob = load(_search) { delay(400); api.search(query.trim()) }
    }

    fun openAudit(input: String): Boolean {
        val mint = parseMint(input) ?: return false
        activeMint = mint
        auditJob?.cancel()
        quoteJob?.cancel()
        _quote.value = Load.Idle
        auditJob = load(_audit) { api.audit(mint).also { earn(HunterReward.AUDIT) } }
        return true
    }

    fun closeAudit() {
        activeMint = null
        auditJob?.cancel()
        quoteJob?.cancel()
        _audit.value = Load.Idle
        _quote.value = Load.Idle
    }

    fun retryAudit() {
        activeMint?.let { openAudit(it) }
    }

    fun getQuote(mint: String, lamports: Long) {
        quoteJob?.cancel()
        quoteJob = load(_quote) { api.quote(SOL_MINT, mint, lamports) }
    }

    fun refreshSeeker(address: String? = _uiState.value.address) {
        seekerJob?.cancel()
        _seeker.value = Load.Idle
        if (address != null) seekerJob = load(_seeker) { api.seeker(address) }
    }

    fun addAlert(alert: PriceAlert) {
        val existing = _alerts.value.filterNot { it.mint == alert.mint && it.metric == alert.metric && it.target == alert.target }
        updateAlerts((existing + alert).takeLast(40))
        earn(HunterReward.PRICE_ALERT)
    }

    fun removeAlert(alert: PriceAlert) = updateAlerts(_alerts.value - alert)

    private fun earn(reward: HunterReward) {
        val progress = _hunter.value.earn(reward)
        hunterPrefs.edit().putInt("hunterXp", progress.xp).putInt("scannedCount", progress.scannedCount).apply()
        _hunter.value = progress
    }

    fun monitorAlerts(active: Boolean) {
        alertJob?.cancel()
        if (!active) return
        alertJob = viewModelScope.launch {
            while (true) {
                _alerts.value.filterNot { it.triggered }.groupBy { it.mint }.forEach { (mint, alerts) ->
                    val audit = try {
                        api.audit(mint)
                    } catch (error: CancellationException) {
                        throw error
                    } catch (_: Exception) {
                        return@forEach
                    }
                    alerts.filter { it in _alerts.value && matchesAlert(it, audit) }.forEach { alert ->
                        if (AlertNotifier.post(getApplication(), alert.hashCode(), "${alert.symbol} alert",
                                "${alert.metric.label} ${alert.target} USD")) {
                            updateAlerts(_alerts.value.map { if (it == alert) it.copy(triggered = true) else it })
                        }
                    }
                }
                delay(60_000)
            }
        }
    }

    fun pinToken(audit: Audit): Boolean {
        val pinned = GeckoLensWidgetProvider.pin(getApplication(), audit)
        _pinned.value = audit.mint
        return pinned
    }

    private fun readAlerts(): List<PriceAlert> = runCatching {
        JSONArray(prefs.getString("items", "[]")).objects {
            PriceAlert(getString("mint"), getString("symbol"), getDouble("target"),
                AlertMetric.valueOf(getString("metric")), getBoolean("triggered"))
        }
    }.getOrDefault(emptyList())

    private fun updateAlerts(alerts: List<PriceAlert>) {
        _alerts.value = alerts
        prefs.edit().putString("items", JSONArray(alerts.map {
            JSONObject().put("mint", it.mint).put("symbol", it.symbol).put("target", it.target)
                .put("metric", it.metric.name).put("triggered", it.triggered)
        }).toString()).apply()
    }

    private fun <T> load(target: MutableStateFlow<Load<T>>, action: suspend () -> T): Job {
        target.value = Load.Loading
        return viewModelScope.launch {
            target.value = try {
                Load.Ready(action())
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Load.Error(error.message ?: "Data is temporarily unavailable.")
            }
        }
    }

    private suspend fun perform(action: suspend () -> String?) {
        if (_uiState.value.isLoading) return
        _uiState.update { it.copy(isLoading = true, message = null) }
        try {
            val message = action()
            _uiState.update { it.copy(message = message) }
        } catch (e: SeekerConnectException) {
            _uiState.update { it.copy(message = "Failed: ${e.code}") }
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            _uiState.update { it.copy(message = "Wallet action failed. Please try again.") }
        } finally {
            _uiState.update { it.copy(isLoading = false) }
        }
    }
}

internal fun extractWalletSignature(message: ByteArray, signed: ByteArray): ByteArray? {
    val signatureBytes = 64
    if (signed.size == signatureBytes) return signed
    if (signed.size != message.size + signatureBytes || !message.contentEquals(signed.copyOf(message.size))) return null
    return signed.copyOfRange(message.size, signed.size)
}

internal fun matchesAlert(alert: PriceAlert, audit: Audit): Boolean = when (alert.metric) {
    AlertMetric.PRICE_ABOVE -> audit.price?.let { it >= alert.target } == true
    AlertMetric.LIQUIDITY_BELOW -> audit.liquidity?.let { it <= alert.target } == true
}
