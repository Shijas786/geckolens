package com.geckolens

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import com.funkatronics.encoders.Base58
import com.geckolens.data.*
import com.geckolens.util.FeedbackEngine
import com.geckolens.util.parseMint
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
    private val _sweep = MutableStateFlow<Load<Sweep>>(Load.Idle)
    val sweep = _sweep.asStateFlow()
    private val _walletPrices = MutableStateFlow<Load<WalletPrices>>(Load.Idle)
    val walletPrices = _walletPrices.asStateFlow()
    private var priceJob: Job? = null
    private var sweepJob: Job? = null
    private val watch = AlertStore(application)
    private val hunterPrefs = application.getSharedPreferences("geckolens_hunter", Application.MODE_PRIVATE)
    private val _hunter = MutableStateFlow(HunterProgress(
        xp = hunterPrefs.getInt("hunterXp", 0),
        scannedCount = hunterPrefs.getInt("scannedCount", 0),
    ))
    internal val hunter = _hunter.asStateFlow()
    private val _alerts = MutableStateFlow(watch.read())
    internal val scanRequested = MutableStateFlow(false)
    internal val alertRequested = MutableStateFlow<String?>(null)
    internal val skin = MutableStateFlow(HunterRank.entries.find { it.name == hunterPrefs.getString("skin", null) })
    val trending = _trending.asStateFlow()
    val newPools = _newPools.asStateFlow()
    val search = _search.asStateFlow()
    val rwa = _rwa.asStateFlow()
    val audit = _audit.asStateFlow()
    val quote = _quote.asStateFlow()
    val fiat = _fiat.asStateFlow()
    val seeker = _seeker.asStateFlow()
    val alerts = _alerts.asStateFlow()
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
                if (_uiState.value.address != address) {
                    sweepJob?.cancel()
                    _sweep.value = Load.Idle
                }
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

    fun openAudit(input: String, openAlert: Boolean = false): Boolean {
        val mint = parseMint(input) ?: return false
        alertRequested.value = if (openAlert) mint else null
        scanRequested.value = false
        activeMint = mint
        auditJob?.cancel()
        quoteJob?.cancel()
        _quote.value = Load.Idle
        auditJob = load(_audit) { api.audit(mint).also { earn(HunterReward.AUDIT) } }
        return true
    }

    fun closeAudit() {
        alertRequested.value = null
        activeMint = null
        auditJob?.cancel()
        quoteJob?.cancel()
        _audit.value = Load.Idle
        _quote.value = Load.Idle
    }

    fun retryAudit() {
        activeMint?.let { openAudit(it, alertRequested.value == it) }
    }

    internal suspend fun comparisonAudit(mint: String) = api.audit(mint)

    internal suspend fun mintProfile(mint: String) = api.mintProfile(mint)

    fun getQuote(mint: String, lamports: Long) {
        quoteJob?.cancel()
        quoteJob = load(_quote) { api.quote(SOL_MINT, mint, lamports.toString()) }
    }

    fun refreshWallet() {
        val address = _uiState.value.address ?: return
        if (seekerJob?.isActive != true) refreshSeeker(address)
        priceJob?.cancel()
        priceJob = load(_walletPrices, api::walletPrices)
        sweepJob?.cancel()
        sweepJob = load(_sweep) { api.sweep(address) }
    }

    suspend fun exitQuote(mint: String, raw: String) = api.quote(mint, USDC_MINT, raw)

    fun refreshSeeker(address: String? = _uiState.value.address) {
        seekerJob?.cancel()
        _seeker.value = Load.Idle
        if (address != null) seekerJob = load(_seeker) { api.seeker(address) }
    }

    fun addAlert(alert: PriceAlert) {
        updateAlerts { alerts ->
            (alerts.filterNot { it.sameThreshold(alert) } + alert).takeLast(40)
        }
        earn(HunterReward.PRICE_ALERT)
    }

    fun removeAlert(alert: PriceAlert) = updateAlerts { alerts -> alerts.filterNot { it.sameThreshold(alert) } }

    private fun PriceAlert.sameThreshold(other: PriceAlert) =
        mint == other.mint && metric == other.metric && (metric == AlertMetric.WATCH || target == other.target)

    private fun earn(reward: HunterReward) {
        val progress = _hunter.value.earn(reward)
        hunterPrefs.edit().putInt("hunterXp", progress.xp).putInt("scannedCount", progress.scannedCount).apply()
        _hunter.value = progress
    }

    fun monitorAlerts(active: Boolean) {
        alertJob?.cancel()
        if (!active) return
        _alerts.value = watch.read()
        watch.schedule()
        alertJob = viewModelScope.launch {
            while (true) {
                watch.check(api)
                _alerts.value = watch.read()
                delay(60_000)
            }
        }
    }

    internal fun equip(rank: HunterRank?) {
        if (rank != null && rank > hunter.value.rank) return
        hunterPrefs.edit().putString("skin", rank?.name).apply()
        skin.value = rank
    }

    private fun updateAlerts(edit: (List<PriceAlert>) -> List<PriceAlert>) {
        val alerts = edit(watch.read())
        watch.save(alerts)
        _alerts.value = alerts
        watch.schedule()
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

internal fun matchesAlert(alert: PriceAlert, audit: Audit): Boolean = alert.mint == audit.mint && !audit.stale && when (alert.metric) {
    AlertMetric.WATCH -> alert.changes(audit).isNotEmpty()
    AlertMetric.PRICE_ABOVE -> audit.price?.let { it >= alert.target } == true
    AlertMetric.LIQUIDITY_BELOW -> audit.liquidity?.let { it <= alert.target } == true
}
