package com.geckolens.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.geckolens.HunterProgress
import com.geckolens.HunterRank
import com.geckolens.widget.GeckoLensWidgetProvider
import com.geckolens.widget.WidgetKind
import androidx.compose.ui.platform.LocalContext
import com.geckolens.MainViewModel
import com.geckolens.R
import com.geckolens.WalletUiState
import com.geckolens.data.*
import com.geckolens.ui.theme.*
import com.geckolens.util.AlertNotifier
import com.geckolens.util.FeedbackEngine
import com.solanamobile.seekerconnect.compose.SeekerConnectButton
import com.solanamobile.seekerconnect.compose.SeekerConnectDialogs
import java.util.UUID
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

private enum class Tab(val label: String, val art: Int, val tint: Color) {
    RADAR("Radar", R.drawable.radar, Color(0xFF69ECFF)),
    LENS("Lens", R.drawable.scope, GeckoLime),
    RWA("RWA", R.drawable.treasure, CautionAmber),
    WALLET("Wallet", R.drawable.satchel, Color(0xFFC8ADFF)),
}

@Composable
fun GeckoLensScreen(host: ComponentActivity, model: MainViewModel) {
    var tab by rememberSaveable { mutableStateOf(Tab.RADAR) }
    var new by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val wallet by model.uiState.collectAsStateWithLifecycle()
    val audit by model.audit.collectAsStateWithLifecycle()
    val hunter by model.hunter.collectAsStateWithLifecycle()
    val skin by model.skin.collectAsStateWithLifecycle()
    val scan by model.scanRequested.collectAsStateWithLifecycle()
    LaunchedEffect(scan) {
        if (scan) {
            tab = Tab.LENS
            model.scanRequested.value = false
        }
    }
    var lastRank by remember { mutableStateOf(hunter.rank) }
    LaunchedEffect(hunter.rank) {
        if (hunter.rank > lastRank) {
            lastRank = hunter.rank
            kotlinx.coroutines.delay(550)
            val result = (model.audit.value as? Load.Ready)?.data
            if (model.audit.value is Load.Idle || result?.risk == RiskLevel.SAFE) {
                FeedbackEngine.react(host, FeedbackEngine.Reaction.CHEER)
            }
        }
    }
    val initialFeed by model.trending.collectAsStateWithLifecycle()
    var firstLaunch by rememberSaveable { mutableStateOf(true) }
    LaunchedEffect(initialFeed, tab, audit) {
        if (initialFeed !is Load.Loading || tab != Tab.RADAR || audit !is Load.Idle) firstLaunch = false
    }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    fun show(message: String) { scope.launch { snackbar.showSnackbar(message) } }
    fun open(mint: String) {
        if (!model.openAudit(mint)) show("Enter a valid Solana mint address.")
    }
    BackHandler(audit !is Load.Idle) { model.closeAudit() }
    val pages = rememberSaveableStateHolder()
    CompositionLocalProvider(LocalHunterRank provides (skin ?: hunter.rank)) {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                if (audit is Load.Idle) Dock(tab) { tab = it }
            },
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
                val page = Modifier.widthIn(max = 600.dp).fillMaxSize()
                if (firstLaunch && initialFeed is Load.Loading && audit is Load.Idle && tab == Tab.RADAR) {
                    Column(page, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        Valley { Pip(Modifier.align(Alignment.Center).size(236.dp), searching = true) }
                        Display("GeckoLens", 36)
                        Text("Finding Solana pools", Modifier.padding(vertical = 14.dp), color = Muted)
                        LinearProgressIndicator(Modifier.width(158.dp), trackColor = Raised)
                    }
                } else if (audit !is Load.Idle) {
                    AuditScreen(page, host, model, wallet, audit, model::retryAudit, ::show)
                } else Crossfade(tab, animationSpec = tween(220), label = "Main tab") { current ->
                    pages.SaveableStateProvider(current.name) {
                        when (current) {
                            Tab.RADAR -> {
                                val fresh by model.newPools.collectAsStateWithLifecycle()
                                val search by model.search.collectAsStateWithLifecycle()
                                RadarScreen(page, wallet.address, query, new, hunter, model::equip,
                                    if (query.isNotBlank()) search else if (new) fresh else initialFeed,
                                    onQuery = { query = it; model.search(it) },
                                    onToggle = { new = it; if (it && fresh is Load.Idle) model.loadPools(true) },
                                    onWallet = { tab = Tab.WALLET }, onScan = { tab = Tab.LENS },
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
                }
                RewardPill(hunter, Modifier.align(Alignment.BottomCenter).padding(20.dp))
            }
        }
    }
    SeekerConnectDialogs(model.dialogs)
}

@Composable
private fun Dock(selected: Tab, choose: (Tab) -> Unit) {
    Column(Modifier.background(Color(0xFF191929)).navigationBarsPadding()) {
        HorizontalDivider(color = Border)
        Row(Modifier.fillMaxWidth().selectableGroup().heightIn(min = 78.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Tab.entries.forEach { tab ->
                val active = tab == selected
                val pop = animateFloatAsState(if (active) 1f else 0f,
                    spring(dampingRatio = .53f, stiffness = 350f), label = "Dock bounce")
                Column(Modifier.weight(1f)
                    .selectable(selected = active, role = Role.Tab, onClick = { choose(tab) })
                    .padding(bottom = 7.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.fillMaxWidth().height(51.dp), contentAlignment = Alignment.Center) {
                        Canvas(Modifier.matchParentSize()) {
                            val t = pop.value.coerceIn(0f, 1f)
                            drawRect(Brush.radialGradient(listOf(tab.tint.copy(alpha = .34f * t), Color.Transparent),
                                center, size.height * .86f))
                            val width = 32.dp.toPx() * t
                            drawRoundRect(tab.tint, Offset(center.x - width / 2, 0f), Size(width, 3.dp.toPx()),
                                androidx.compose.ui.geometry.CornerRadius(3.dp.toPx()))
                        }
                        Image(painterResource(tab.art), null, Modifier.size(36.dp).graphicsLayer {
                            val t = pop.value
                            alpha = .80f + .2f * t.coerceIn(0f, 1f)
                            scaleX = 1f + t * .23f
                            scaleY = scaleX
                            translationY = (2f - 3f * t).dp.toPx()
                            rotationZ = 36f * t * (1f - t)
                        })
                    }
                    Text(tab.label, color = if (active) tab.tint else Muted, style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium)
                }
            }
        }
    }
}

private val gutter = Modifier.padding(horizontal = 19.dp)

@Composable
private fun Watchlist(open: (String) -> Unit, scan: () -> Unit) {
    val context = LocalContext.current
    val revision by GeckoLensWidgetProvider.revision.collectAsStateWithLifecycle()
    val pins = remember(revision) { GeckoLensWidgetProvider.pins(context, WidgetKind.WATCH) }
    val scope = rememberCoroutineScope()
    var expanded by rememberSaveable { mutableStateOf(true) }
    var refreshing by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (pins.isNotEmpty()) GeckoLensWidgetProvider.refresh(context, WidgetKind.WATCH)
    }
    if (pins.isEmpty()) {
        Row(gutter.padding(bottom = 12.dp).clip(RoundedCornerShape(23.dp))
            .background(Brush.horizontalGradient(listOf(Color(0xFF392660), Elevated)))
            .clickable { open("BonkUg9t46HnxF4erZzmnB4Ae6oEcDS4V66zqUoUhwWY") }
            .padding(horizontal = 14.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(R.drawable.scope), null, Modifier.size(44.dp))
            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                Text("The Bonk challenge", fontWeight = FontWeight.Bold)
                Text("Two mints. Which one is listed?", color = Muted, style = MaterialTheme.typography.bodySmall)
            }
            Text("Try it →", color = GeckoLime, style = MaterialTheme.typography.labelLarge)
        }
        return
    }
    Column(gutter.padding(bottom = 12.dp).clip(RoundedCornerShape(23.dp))
        .background(Brush.horizontalGradient(listOf(Color(0xFF392660), Elevated)))) {
        Row(Modifier.padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).clickable { expanded = !expanded }.heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.radar), null, Modifier.size(31.dp))
                Text("  Watchlist", fontWeight = FontWeight.Bold)
                Icon(if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, "Toggle watchlist")
            }
            IconButton(onClick = scan) { Icon(Icons.Outlined.QrCodeScanner, "Scan a mint", tint = GeckoLime) }
            IconButton(onClick = {
                scope.launch {
                    refreshing = true
                    try { GeckoLensWidgetProvider.refresh(context, WidgetKind.WATCH) } finally { refreshing = false }
                }
            }, enabled = !refreshing) {
                if (refreshing) CircularProgressIndicator(Modifier.size(17.dp), strokeWidth = 2.dp)
                else Icon(Icons.Outlined.Refresh, "Refresh watchlist")
            }
        }
        AnimatedVisibility(expanded) {
            Column {
                pins.forEach { pin ->
                    Row(Modifier.clickable { open(pin.mint) }.padding(start = 17.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(pin.symbol, maxLines = 1, fontWeight = FontWeight.Bold)
                            Text(pin.tag, style = MaterialTheme.typography.labelSmall, color = Muted)
                            if (pin.marketNote.isNotEmpty()) {
                                Text(pin.marketNote, style = MaterialTheme.typography.labelSmall, color = Muted)
                            }
                        }
                        Text(pin.price, style = MaterialTheme.typography.labelLarge)
                        Text(pin.change, Modifier.padding(start = 10.dp), color = Color(pin.color), style = MaterialTheme.typography.labelLarge)
                        IconButton(onClick = { GeckoLensWidgetProvider.remove(context, pin.mint) }) {
                            Icon(Icons.Outlined.Close, "Remove ${pin.symbol}", Modifier.size(16.dp), tint = Muted)
                        }
                    }
                }
                Row(Modifier.padding(start = 17.dp, bottom = 10.dp)) {
                    Attribution()
                    if (GeckoLensWidgetProvider.stale(context, WidgetKind.WATCH)) {
                        Text(" · Last known", color = CautionAmber, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun RadarScreen(
    modifier: Modifier, wallet: String?, query: String, new: Boolean, hunter: HunterProgress,
    equip: (HunterRank?) -> Unit, state: Load<List<Pool>>, onQuery: (String) -> Unit, onToggle: (Boolean) -> Unit, onWallet: () -> Unit, onScan: () -> Unit,
    retry: () -> Unit, open: (String) -> Unit,
) {
    var details by rememberSaveable { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    BackHandler(query.isNotEmpty()) {
        focus.clearFocus()
        onQuery("")
    }
    val showFlow = LocalDensity.current.fontScale <= 1.1f
    LazyColumn(modifier.imePadding(), contentPadding = PaddingValues(bottom = 20.dp)) {
        item { if (query.isBlank()) HunterHud(hunter, wallet, onWallet, equip) }
        item { if (query.isBlank()) Watchlist(open, onScan) }
        item {
            Row(gutter.fillMaxWidth().padding(top = if (query.isBlank()) 0.dp else 12.dp)
                .background(Elevated, CircleShape).heightIn(min = 52.dp).padding(start = 16.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Search, null, Modifier.size(22.dp), tint = Muted)
                Spacer(Modifier.width(10.dp))
                BasicTextField(query, onQuery, Modifier.weight(1f), singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = Ink), cursorBrush = SolidColor(GeckoLime),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                    decorationBox = { inner ->
                        Box(Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) {
                            if (query.isEmpty()) Text("Search token or mint", color = Muted, maxLines = 1,
                                style = MaterialTheme.typography.bodyMedium)
                            inner()
                        }
                    })
                if (query.isNotEmpty()) IconButton(onClick = { onQuery(""); focus.clearFocus() }) {
                    Icon(Icons.Outlined.Close, "Clear search")
                } else IconButton(onClick = onScan) {
                    Icon(Icons.Outlined.QrCodeScanner, "Scan token QR", tint = GeckoLime)
                }
            }
        }
        item {
            Row(Modifier.padding(start = 19.dp, end = 7.dp, top = 11.dp).fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically) {
                if (query.isBlank()) {
                    listOf("Trending", "New pools").forEachIndexed { index, label ->
                        val selected = new == (index == 1)
                        Column(Modifier.selectable(selected, role = Role.Tab, onClick = { onToggle(index == 1) })
                            .heightIn(min = 48.dp).padding(end = 18.dp), verticalArrangement = Arrangement.Center) {
                            Text(label, color = if (selected) Ink else Muted, style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(5.dp))
                            Box(Modifier.width(23.dp).height(3.dp).background(if (selected) GeckoLime else Color.Transparent, CircleShape))
                        }
                    }
                } else Text("Results", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.weight(1f))
                IconToggleButton(checked = details, onCheckedChange = { details = it }) {
                    Icon(if (details) Icons.Outlined.ViewHeadline else Icons.Outlined.Tune,
                        if (details) "Compact rows" else "Show pool metrics", tint = if (details) GeckoLime else Muted)
                }
                IconButton(onClick = retry, enabled = state !is Load.Loading) {
                    Icon(Icons.Outlined.Refresh, "Refresh pools", tint = Muted)
                }
            }
            Row(gutter.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                if ((state as? Load.Ready)?.data?.firstOrNull()?.source == "DEX Screener") {
                    Text("Source: DEX Screener", style = MaterialTheme.typography.labelSmall, color = Muted)
                } else Attribution()
                Text("Price  /  24h", style = MaterialTheme.typography.labelSmall, color = Muted)
            }
            if (state is Load.Ready && state.data.firstOrNull()?.stale == true) {
                Text("Delayed feed · up to 10 minutes old", gutter, color = CautionAmber,
                    style = MaterialTheme.typography.labelMedium)
            }
        }
        when (state) {
            is Load.Ready -> if (state.data.isEmpty()) item { Box(gutter) { StatusPanel(state, "No pools found.") } }
            else items(state.data.distinctBy { it.address }, key = { it.address }) { pool ->
                PoolRow(pool, details, showFlow, open, Modifier.animateItem())
            }
            Load.Loading -> item {
                LinearProgressIndicator(gutter.fillMaxWidth().padding(top = 14.dp), trackColor = Raised)
            }
            else -> item { Box(gutter) { StatusPanel(state, "No pools loaded.", retry) } }
        }
    }
}

@Composable
private fun PoolRow(pool: Pool, details: Boolean, showFlow: Boolean, open: (String) -> Unit, modifier: Modifier) {
    Column(modifier.fillMaxWidth().clickable(enabled = pool.mint.isNotBlank(), onClickLabel = "Audit ${pool.symbol}") {
        open(pool.mint)
    }.then(gutter)) {
        Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            TokenMark(pool.mint, pool.symbol, pool.imageUrl)
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f).padding(end = 8.dp)) {
                Text(pool.symbol, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(pool.name, color = Muted, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (!details && showFlow && pool.buys != null && pool.sells != null) {
                val total = pool.buys.toDouble() + pool.sells
                if (total > 0) BuyShare((pool.buys / total).toFloat().coerceIn(0f, 1f))
            }
            Column(Modifier.widthIn(min = 97.dp), horizontalAlignment = Alignment.End) {
                Text(price(pool.price), style = MaterialTheme.typography.labelLarge)
                Text(percent(pool.change), style = MaterialTheme.typography.labelLarge, color = changeColor(pool.change))
            }
        }
        AnimatedVisibility(details) {
            Column(Modifier.padding(bottom = 15.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Metric("Liquidity", compact(pool.liquidity), Modifier.weight(1f))
                    Metric("24h volume", compact(pool.volume), Modifier.weight(1f))
                    Metric("DEX", pool.dex ?: "—", Modifier.weight(1f))
                }
                PressureBar(pool.buys, pool.sells)
            }
        }
        HorizontalDivider(color = Border.copy(alpha = .65f))
    }
}

@Composable
private fun BuyShare(ratio: Float) {
    val progress = animateFloatAsState(ratio, tween(500), label = "Share of buys")
    Column(Modifier.padding(end = 10.dp).width(57.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("${(ratio * 100).roundToInt()}% buys", color = Muted, style = MaterialTheme.typography.labelSmall)
        Canvas(Modifier.fillMaxWidth().height(7.dp)) {
            val step = size.width / 12
            val width = step * .73f
            repeat(12) { i ->
                val start = Offset(i * step, 0f)
                drawRect(RiskCoral, start, Size(width, size.height))
                drawRect(SolanaMint, start, Size(width * (progress.value * 12 - i).coerceIn(0f, 1f), size.height))
            }
        }
    }
}

@Composable
internal fun PressureBar(buys: Int?, sells: Int?) {
    if (buys == null || sells == null) return
    val count = buys.toDouble() + sells
    if (count <= 0) return
    val ratio = (buys / count).toFloat().coerceIn(0f, 1f)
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
    LazyColumn(modifier, contentPadding = PaddingValues(bottom = 20.dp)) {
        item { RouteHeader("Real assets", "Compare Solana prices with market references.", R.drawable.treasure) }
        item {
            Row(gutter.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Attribution()
                if ((state as? Load.Ready)?.data?.firstOrNull()?.source == "Jupiter")
                    Text("Markets: Jupiter", color = Muted, style = MaterialTheme.typography.labelSmall)
                IconButton(onClick = retry, enabled = state !is Load.Loading) { Icon(Icons.Outlined.Refresh, "Refresh assets") }
            }
        }
        when (state) {
            is Load.Ready -> if (state.data.isEmpty()) item { Box(gutter) { StatusPanel(state, "No RWA markets available.") } }
            else items(state.data, key = { it.mint }) { asset ->
                Panel(gutter.padding(bottom = 12.dp), onClick = { open(asset.mint) }) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        val accent = when (asset.category) {
                            "Treasury" -> SolanaMint
                            "Commodity" -> CautionAmber
                            else -> SolanaViolet
                        }
                        TokenMark(asset.mint, asset.symbol, asset.imageUrl)
                        Spacer(Modifier.width(11.dp))
                        Column(Modifier.weight(1f)) {
                            Text(asset.symbol, style = MaterialTheme.typography.titleMedium)
                            Text(asset.name, color = Muted, style = MaterialTheme.typography.bodyMedium)
                        }
                        Badge(asset.category, accent)
                    }
                    HorizontalDivider()
                    Row(Modifier.fillMaxWidth()) {
                        Metric("Solana price", price(asset.price), Modifier.weight(1.1f))
                        Metric("Reference", price(asset.reference), Modifier.weight(1f))
                        Metric("Spread", percent(asset.spread), Modifier.weight(.85f), changeColor(asset.spread))
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("Liq.  ${compact(asset.liquidity)}", Modifier.weight(1f), color = Muted, style = MaterialTheme.typography.labelMedium)
                        Text("Open audit", color = GeckoLime, style = MaterialTheme.typography.labelLarge)
                        Icon(Icons.Outlined.ChevronRight, null, Modifier.size(18.dp), tint = GeckoLime)
                    }
                }
            }
            else -> item { Box(gutter) { StatusPanel(state, "No RWA markets loaded.", retry) } }
        }
    }
}

@Composable
private fun WalletScreen(modifier: Modifier, host: ComponentActivity, model: MainViewModel, wallet: WalletUiState, show: (String) -> Unit) {
    val seeker by model.seeker.collectAsStateWithLifecycle()
    val sweep by model.sweep.collectAsStateWithLifecycle()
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
    LazyColumn(modifier, contentPadding = PaddingValues(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { RouteHeader("Wallet", "Seeker holdings and token alerts.", R.drawable.satchel) }
        item {
            Panel(gutter) {
                Text("Mobile Wallet Adapter", style = MaterialTheme.typography.titleMedium)
                val address = wallet.address
                if (address == null) {
                    SeekerConnectButton(onClick = { model.connect(host) }, enabled = !wallet.isLoading)
                } else {
                    Text(address, color = Muted, style = MaterialTheme.typography.bodySmall)
                    when (val state = seeker) {
                        is Load.Ready -> {
                            val data = state.data
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Badge(if (data.hasSgt) "SGT verified" else "No SGT", if (data.hasSgt) SolanaMint else Muted)
                                Badge(if (data.hasSkr) "SKR verified" else "No SKR", if (data.hasSkr) SolanaViolet else Muted)
                            }
                            Badge(data.tier, CautionAmber)
                            Row(Modifier.fillMaxWidth()) {
                                Metric("SOL balance", "${data.solBalance} SOL", Modifier.weight(1f))
                                Metric("SKR balance", "${data.skrBalance} SKR", Modifier.weight(1f))
                            }
                        }
                        else -> StatusPanel(state, "Wallet holdings unavailable.") { model.refreshSeeker() }
                    }
                    SpringButton(modifier = Modifier.fillMaxWidth(), onClick = { model.signMessage(host, "GeckoLens wallet verification\nWallet: $address\nNonce: ${UUID.randomUUID()}\nThis message does not authorize a transaction.") },
                        enabled = !wallet.isLoading) { Text("Sign Verification Message") }
                    TextButton(onClick = { model.disconnect() }, enabled = !wallet.isLoading) { Text("Disconnect") }
                }
                wallet.message?.let { Text(it, color = Muted, style = MaterialTheme.typography.bodySmall) }
            }
        }
        if (wallet.address != null) {
            val result = (sweep as? Load.Ready)?.data?.takeIf { it.owner == wallet.address }
            item {
                Panel(gutter) {
                    Text("Wallet sweep", style = MaterialTheme.typography.titleLarge)
                    Text("Check up to 30 SPL and Token-2022 mints with positive balances and nonzero decimals. Read only.",
                        color = Muted, style = MaterialTheme.typography.bodySmall)
                    if (result != null) {
                        val collisions = result.holdings.count { it.status == "DIFFERENT_MINT" }
                        Text("${result.holdings.size} of ${result.total} checked · $collisions ticker conflicts",
                            color = if (collisions > 0) CautionAmber else Ink)
                        if (result.stale) Text("Last known token list", color = CautionAmber)
                        Text("Tap a mint to audit or test an exit. $ATTRIBUTION", color = Muted,
                            style = MaterialTheme.typography.bodySmall)
                    }
                    if (sweep is Load.Error) Text((sweep as Load.Error).message, color = CautionAmber)
                    OutlinedButton(onClick = model::sweepWallet, enabled = sweep != Load.Loading) {
                        Text(if (sweep == Load.Loading) "Checking mints…" else "Sweep my wallet")
                    }
                }
            }
            items(result?.holdings.orEmpty(), key = { it.mint }) { token ->
                Panel(gutter, onClick = { model.openAudit(token.mint) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("${token.units} ${token.symbol}", fontWeight = FontWeight.Bold)
                            Text("${token.mint.take(6)}…${token.mint.takeLast(6)}", color = Muted)
                        }
                        when (token.status) {
                            "LISTED" -> Badge("Listed mint", SolanaMint)
                            "DIFFERENT_MINT" -> Badge("Different mint", CautionAmber)
                            "UNLISTED" -> Badge("Not listed", Muted)
                            else -> Badge("Unknown", Muted)
                        }
                    }
                    if (token.frozen) Text("Includes a frozen account", color = CautionAmber)
                }
            }
        }
        item {
            var voice by remember { mutableStateOf(FeedbackEngine.voiceEnabled(host)) }
            Panel(gutter) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Pip(Modifier.size(50.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Pip’s voice", style = MaterialTheme.typography.titleMedium)
                        Text("Scans, warnings and rank-ups", color = Muted, style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(checked = voice, onCheckedChange = {
                        voice = it
                        FeedbackEngine.enableVoice(host, it)
                    })
                }
            }
        }
        item {
            Panel(gutter) {
                Text("Mint Watch & alerts", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
                Text("Checks every minute here and periodically in the background.", color = Muted)
                OutlinedButton(onClick = {
                    if (Build.VERSION.SDK_INT >= 33 && host.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                        permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else testAlert()
                }) { Text("Test Alert Now") }
                if (alerts.isEmpty()) Text("No alerts yet. Open a token audit to add one.", color = Muted)
            }
        }
        items(alerts) { alert ->
            Panel(gutter) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(alert.symbol, fontWeight = FontWeight.Bold)
                        Text("${alert.mint.take(5)}…${alert.mint.takeLast(5)}", color = Muted)
                        Text(if (alert.metric == AlertMetric.WATCH) "Mint Watch" else "${alert.metric.label} ${price(alert.target)}", color = Muted)
                    }
                    Badge(if (alert.triggered) "Triggered" else "Watching", if (alert.triggered) CautionAmber else SolanaMint)
                    IconButton(onClick = { model.removeAlert(alert) }) { Icon(Icons.Outlined.Close, "Remove alert") }
                }
            }
        }
    }
}
