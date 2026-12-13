package com.geckolens.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.geckolens.MainViewModel
import com.geckolens.HunterProgress
import com.geckolens.WalletUiState
import com.geckolens.data.*
import com.geckolens.ui.theme.*
import com.geckolens.util.AlertNotifier
import com.geckolens.util.FeedbackEngine
import com.solanamobile.seekerconnect.compose.SeekerConnectButton
import com.solanamobile.seekerconnect.compose.SeekerConnectDialogs
import kotlinx.coroutines.launch
import java.util.UUID

private enum class Tab(val label: String, val icon: ImageVector) {
    RADAR("Radar", Icons.Outlined.Radar),
    LENS("Lens", Icons.Outlined.CenterFocusStrong),
    RWA("RWA", Icons.Outlined.AccountBalance),
    WALLET("Wallet", Icons.Outlined.AccountBalanceWallet),
}

@Composable
fun GeckoLensScreen(host: ComponentActivity, model: MainViewModel) {
    var tab by rememberSaveable { mutableStateOf(Tab.RADAR) }
    var new by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val wallet by model.uiState.collectAsStateWithLifecycle()
    val audit by model.audit.collectAsStateWithLifecycle()
    val hunter by model.hunter.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    fun show(message: String) { scope.launch { snackbar.showSnackbar(message) } }
    fun open(mint: String) {
        if (!model.openAudit(mint)) show("Enter a valid Solana mint address.")
    }
    BackHandler(audit !is Load.Idle) { model.closeAudit() }
    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            if (audit is Load.Idle) NavigationBar(containerColor = Elevated) {
                Tab.entries.forEach { item ->
                    NavigationBarItem(selected = tab == item, onClick = { tab = item },
                        icon = { Icon(item.icon, contentDescription = null) }, label = { Text(item.label) },
                        colors = NavigationBarItemDefaults.colors(selectedIconColor = SolanaMint,
                            selectedTextColor = SolanaMint, indicatorColor = SolanaMint.copy(alpha = .13f),
                            unselectedIconColor = Muted, unselectedTextColor = Muted))
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            val page = Modifier.fillMaxSize()
            if (audit !is Load.Idle) {
                AuditScreen(page, host, model, wallet, audit, model::retryAudit, ::show)
            } else Crossfade(tab, animationSpec = tween(220), label = "Main tab") { current ->
                when (current) {
                    Tab.RADAR -> {
                        val trending by model.trending.collectAsStateWithLifecycle()
                        val fresh by model.newPools.collectAsStateWithLifecycle()
                        val search by model.search.collectAsStateWithLifecycle()
                        RadarScreen(page, wallet.address, query, new, hunter,
                            if (query.isNotBlank()) search else if (new) fresh else trending,
                            onQuery = { query = it; model.search(it) },
                            onToggle = { new = it; if (it && fresh is Load.Idle) model.loadPools(true) },
                            onWallet = { tab = Tab.WALLET },
                            retry = { if (query.isNotBlank()) model.search(query) else model.loadPools(new) }, open = ::open)
                    }
                    Tab.LENS -> LensScreen(page, ::open)
                    Tab.RWA -> {
                        val rwa by model.rwa.collectAsStateWithLifecycle()
                        LaunchedEffect(Unit) { if (rwa is Load.Idle) model.loadRwa() }
                        RwaScreen(page, rwa, model::loadRwa, ::open)
                    }
                    Tab.WALLET -> WalletScreen(page, host, model, wallet, ::show)
                }
            }
            RewardPill(hunter, Modifier.align(Alignment.BottomEnd).padding(20.dp))
        }
    }
    SeekerConnectDialogs(model.dialogs)
}

@Composable
private fun RadarScreen(
    modifier: Modifier, wallet: String?, query: String, new: Boolean, hunter: HunterProgress, state: Load<List<Pool>>,
    onQuery: (String) -> Unit, onToggle: (Boolean) -> Unit, onWallet: () -> Unit, retry: () -> Unit, open: (String) -> Unit,
) {
    LazyColumn(modifier, contentPadding = PaddingValues(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    Box(Modifier.size(38.dp).background(SolanaMint.copy(alpha = .12f), CircleShape), contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.Radar, contentDescription = null, tint = SolanaMint)
                    }
                    Text("GeckoLens", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(onClick = onWallet, contentPadding = PaddingValues(horizontal = 11.dp)) {
                    Icon(Icons.Outlined.AccountBalanceWallet, null, Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(wallet?.let { "${it.take(4)}…${it.takeLast(4)}" } ?: "Wallet")
                }
            }
        }
        item { RadarBanner(state is Load.Ready && state.data.isNotEmpty()) }
        item { HunterHud(hunter) }
        item {
            OutlinedTextField(query, onQuery, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Search token or mint") },
                leadingIcon = { Icon(Icons.Outlined.Search, null) },
                trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { onQuery("") }) { Icon(Icons.Outlined.Close, "Clear search") } })
        }
        if (query.isBlank()) item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(!new, { onToggle(false) }, { Text("Trending") })
                FilterChip(new, { onToggle(true) }, { Text("New Pools") })
            }
        }
        when (state) {
            is Load.Ready -> if (state.data.isEmpty()) item { StatusPanel(state, "No pools found.") }
            else items(state.data.distinctBy { it.address }, key = { it.address }) { pool -> PoolCard(pool, open) }
            else -> item { StatusPanel(state, "No pools loaded.", retry) }
        }
    }
}

@Composable
private fun PoolCard(pool: Pool, open: (String) -> Unit) {
    Panel(onClick = { open(pool.mint) }.takeIf { pool.mint.isNotBlank() }) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f)) {
                Text(pool.symbol, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                Text(pool.name, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(price(pool.price), fontWeight = FontWeight.Bold)
                Text(percent(pool.change), color = changeColor(pool.change))
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Metric("Liquidity", compact(pool.liquidity), Modifier.weight(1f))
            Metric("24h volume", compact(pool.volume), Modifier.weight(1f))
            Metric("DEX", pool.dex ?: "—", Modifier.weight(1f))
        }
        PressureBar(pool.buys, pool.sells)
    }
}

@Composable
internal fun PressureBar(buys: Int?, sells: Int?) {
    if (buys == null || sells == null) return
    val count = buys.toDouble() + sells
    val ratio = if (count > 0) (buys / count).toFloat().coerceIn(0f, 1f) else .5f
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.fillMaxWidth().height(5.dp).background(RiskCoral.copy(alpha = .58f), CircleShape)) {
            Box(Modifier.fillMaxWidth(ratio).fillMaxHeight().background(SolanaMint, CircleShape))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("$buys buys", color = SolanaMint, style = MaterialTheme.typography.labelSmall)
            Text("$sells sells", color = RiskCoral, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun RwaScreen(modifier: Modifier, state: Load<List<Rwa>>, retry: () -> Unit, open: (String) -> Unit) {
    LazyColumn(modifier, contentPadding = PaddingValues(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { PageHeading("03 / REAL-WORLD ASSETS", "Off-chain value, on-chain.", "Compare Solana prices with market references for tokenized treasuries, commodities and equities.") }
        item { Attribution() }
        when (state) {
            is Load.Ready -> if (state.data.isEmpty()) item { StatusPanel(state, "No RWA markets available.") }
            else items(state.data, key = { it.mint }) { asset ->
                Panel(onClick = { open(asset.mint) }) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(Modifier.weight(1f)) {
                            Text(asset.symbol, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                            Text(asset.name, color = Muted)
                        }
                        Badge(asset.category, GeckoLime)
                    }
                    Row(Modifier.fillMaxWidth()) {
                        Metric("Solana price", price(asset.price), Modifier.weight(1f))
                        Metric("Reference", price(asset.reference), Modifier.weight(1f))
                        Metric("Spread", percent(asset.spread), Modifier.weight(1f), changeColor(asset.spread))
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Metric("Liquidity", compact(asset.liquidity))
                        Text("Open audit →", color = SolanaMint, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
            else -> item { StatusPanel(state, "No RWA markets loaded.", retry) }
        }
    }
}

@Composable
private fun WalletScreen(modifier: Modifier, host: ComponentActivity, model: MainViewModel, wallet: WalletUiState, show: (String) -> Unit) {
    val seeker by model.seeker.collectAsStateWithLifecycle()
    val alerts by model.alerts.collectAsStateWithLifecycle()
    fun testAlert() {
        if (AlertNotifier.post(host, 8787, "GeckoLens test alert", "Your GeckoLens price and liquidity alerts are ready.")) {
            FeedbackEngine.play(host, FeedbackEngine.Cue.SUCCESS)
            show("Test notification sent.")
        } else show("Enable GeckoLens notifications in Android settings.")
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) testAlert() else show("Notification permission was not granted.")
    }
    LazyColumn(modifier, contentPadding = PaddingValues(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { PageHeading("04 / SEEKER", "Wallet & Alerts", "Connect a wallet, check Seeker holdings, and manage token alerts.") }
        item {
            Panel {
                Eyebrow("MOBILE WALLET ADAPTER")
                val address = wallet.address
                if (address == null) {
                    SeekerConnectButton(onClick = { model.connect(host) }, enabled = !wallet.isLoading)
                } else {
                    Text(address, style = MaterialTheme.typography.bodySmall)
                    when (val state = seeker) {
                        is Load.Ready -> {
                            val data = state.data
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Badge(if (data.hasSgt) "SGT verified" else "No SGT", if (data.hasSgt) SolanaMint else Muted)
                                Badge(if (data.hasSkr) "SKR verified" else "No SKR", if (data.hasSkr) SolanaViolet else Muted)
                            }
                            Text(data.tier, color = Muted)
                            Row(Modifier.fillMaxWidth()) {
                                Metric("SOL balance", "${data.solBalance} SOL", Modifier.weight(1f))
                                Metric("SKR balance", "${data.skrBalance} SKR", Modifier.weight(1f))
                            }
                        }
                        else -> StatusPanel(state, "Wallet holdings unavailable.") { model.refreshSeeker() }
                    }
                    SpringButton(onClick = { model.signMessage(host, "GeckoLens wallet verification\nWallet: $address\nNonce: ${UUID.randomUUID()}\nThis message does not authorize a transaction.") },
                        enabled = !wallet.isLoading) { Text("Sign Verification Message") }
                    TextButton(onClick = { model.disconnect() }, enabled = !wallet.isLoading) { Text("Disconnect") }
                }
                wallet.message?.let { Text(it, color = Muted, style = MaterialTheme.typography.bodySmall) }
            }
        }
        item {
            Panel {
                Text("Price Alerts", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
                Text("Thresholds are checked while GeckoLens is open.", color = Muted)
                OutlinedButton(onClick = {
                    if (Build.VERSION.SDK_INT >= 33 && host.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                        permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else testAlert()
                }) { Text("Test Alert Now") }
                if (alerts.isEmpty()) Text("No alerts yet. Open a token audit to add one.", color = Muted)
            }
        }
        items(alerts) { alert ->
            Panel {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(alert.symbol, fontWeight = FontWeight.Bold)
                        Text("${alert.metric.label} ${price(alert.target)}", color = Muted)
                    }
                    Badge(if (alert.triggered) "Triggered" else "Watching")
                    IconButton(onClick = { model.removeAlert(alert) }) { Icon(Icons.Outlined.Close, "Remove alert") }
                }
            }
        }
    }
}
