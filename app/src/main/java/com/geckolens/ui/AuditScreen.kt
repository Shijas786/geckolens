package com.geckolens.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.geckolens.MainViewModel
import com.geckolens.R
import com.geckolens.widget.GeckoLensWidgetProvider
import com.geckolens.widget.WidgetKind
import androidx.compose.ui.res.painterResource
import com.geckolens.WalletUiState
import com.geckolens.data.*
import com.geckolens.ui.theme.*
import com.geckolens.util.FeedbackEngine
import com.geckolens.util.QrGenerator
import com.geckolens.util.solanaPayUri
import java.math.BigDecimal
import java.time.Duration
import java.time.Instant
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlin.math.roundToInt
import kotlin.math.sqrt

@Composable
internal fun AuditScreen(
    modifier: Modifier, host: ComponentActivity, model: MainViewModel, wallet: WalletUiState,
    state: Load<Audit>, retry: () -> Unit, show: (String) -> Unit,
) {
    val audit = (state as? Load.Ready)?.data
    val alternatives = audit?.alternatives.orEmpty()
    var selected by rememberSaveable(audit?.mint) { mutableIntStateOf(0) }
    val other = alternatives.getOrNull(selected) ?: alternatives.firstOrNull()
    val firstProfile = comparisonData(if (other != null) audit?.mint else null, model::mintProfile)
    val otherProfile = comparisonData(other?.mint, model::mintProfile)
    val otherAudit = comparisonData(other?.mint, model::comparisonAudit)
    LaunchedEffect(state) {
        if (state is Load.Loading) {
            kotlinx.coroutines.delay(450)
            FeedbackEngine.react(host, FeedbackEngine.Reaction.CURIOUS)
        } else if (audit != null) {
            FeedbackEngine.play(host, FeedbackEngine.Cue.valueOf(audit.risk.name),
                warning = audit.identity == "DIFFERENT_MINT" || audit.risk == RiskLevel.HIGH_RISK)
        }
    }
    var pay by rememberSaveable(audit?.mint) { mutableStateOf(false) }
    var setAlert by rememberSaveable(audit?.mint) { mutableStateOf(false) }
    var widgetPicker by rememberSaveable(audit?.mint) { mutableStateOf(false) }
    val requested by model.alertRequested.collectAsStateWithLifecycle()
    LaunchedEffect(requested, audit?.mint) {
        if (audit != null && requested == audit.mint) {
            setAlert = true
            model.alertRequested.value = null
        }
    }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        show(if (granted) "Alert saved." else "Alert saved. Enable notifications to receive it.")
    }
    val inset = Modifier.padding(horizontal = 17.dp)
    LazyColumn(modifier, contentPadding = PaddingValues(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Row(Modifier.padding(start = 7.dp, end = 18.dp, top = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { model.closeAudit() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Close audit") }
                Text("Token audit", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                Attribution()
            }
        }
        if (audit == null) item {
            if (state is Load.Loading) {
                Column(Modifier.fillMaxWidth().padding(top = 70.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Valley {
                        Pip(Modifier.align(Alignment.Center).size(206.dp), searching = true)
                    }
                    Display("Checking mint", 23)
                    LinearProgressIndicator(Modifier.padding(top = 20.dp).width(146.dp), trackColor = Raised)
                }
            } else Box(inset) { StatusPanel(state, "No token selected.", retry) }
        }
        if (audit != null) {
            item {
                Row(inset.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    TokenMark(audit.mint, audit.symbol, audit.imageUrl, Modifier.size(49.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(audit.symbol, style = MaterialTheme.typography.titleLarge)
                        Text(audit.name, color = Muted, style = MaterialTheme.typography.bodyMedium)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(price(audit.price), style = MaterialTheme.typography.titleMedium)
                        Text("24h  ${percent(audit.change)}", color = changeColor(audit.change),
                            style = MaterialTheme.typography.labelLarge)
                    }
                }
                SelectionContainer {
                    Text(audit.mint, inset.padding(top = 7.dp), style = MaterialTheme.typography.bodySmall, color = Muted)
                }
                val collision = audit.identity == "DIFFERENT_MINT"
                val label = when (audit.identity) {
                    "LISTED" -> "Mint matches CoinGecko’s Solana list"
                    "DIFFERENT_MINT" -> "Same ticker, different mint"
                    "UNLISTED" -> "Not on CoinGecko’s Solana list"
                    else -> "Mint listing unavailable"
                }
                Column(inset.padding(top = 9.dp).fillMaxWidth().background(
                    if (collision) CautionAmber.copy(alpha = .10f) else Elevated,
                    RoundedCornerShape(16.dp)).padding(horizontal = 14.dp, vertical = 10.dp)) {
                    if (audit.stale) Text("Last known data · up to 10 minutes old", color = CautionAmber)
                    if (audit.registryStale) Text("Cached token list · up to 24 hours old", color = CautionAmber)
                    Text(label, style = MaterialTheme.typography.labelLarge,
                        color = if (collision || audit.registryStale) CautionAmber else if (audit.identity == "LISTED") SolanaMint else Muted)
                    if (other != null) {
                        Text(if (collision) "Names and logos can be copied. Check the full mint before signing."
                            else "Several listed mints share this ticker. Check the full mint before signing.",
                            style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
                    }
                }
                if (other != null) {
                    Column(inset.padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text("Mint comparison", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                            Attribution()
                        }
                        if (alternatives.size > 1) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            alternatives.forEachIndexed { index, option ->
                                FilterChip(selected = option == other, onClick = { selected = index },
                                    modifier = Modifier.weight(1f), label = {
                                        Text("${option.mint.take(4)}…${option.mint.takeLast(4)}", maxLines = 1,
                                            style = MaterialTheme.typography.labelSmall)
                                    })
                            }
                        }
                        val listed = (otherAudit as? Load.Ready)?.data
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.height(IntrinsicSize.Min)) {
                            MintColumn("Your mint", audit.mint, audit.name, audit.symbol, audit,
                                firstProfile, if (collision) CautionAmber else SolanaViolet)
                            MintColumn(if (audit.stale || audit.registryStale) "Cached listing" else "Listed mint",
                                other.mint, other.name ?: other.symbol, other.symbol, listed, otherProfile, SolanaMint)
                        }
                        if (otherAudit is Load.Loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                        if (otherAudit is Load.Error) Text("Listed mint details unavailable. You can still compare addresses.",
                            color = Muted, style = MaterialTheme.typography.bodySmall)
                        Text("A listing doesn’t guarantee safety. A different mint alone doesn’t prove a scam.",
                            style = MaterialTheme.typography.bodySmall, color = Muted)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(modifier = Modifier.weight(1f), onClick = {
                                val text = "Different Solana mints · ${audit.symbol}\n" +
                                    "Checked: https://solscan.io/token/${audit.mint}\n" +
                                    "Compare: https://solscan.io/token/${other.mint}\n" +
                                    "Compare the full addresses before signing. A listing is not a safety guarantee.\n" +
                                    "GeckoLens · $ATTRIBUTION"
                                val share = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                                host.startActivity(Intent.createChooser(share, "Share mint comparison"))
                            }) {
                                Icon(Icons.Outlined.Share, null, Modifier.size(17.dp))
                                Text("  Share both")
                            }
                            SpringButton(modifier = Modifier.weight(1f), onClick = { model.openAudit(other.mint) }) {
                                Text("Audit other mint")
                            }
                        }
                    }
                }
                SafetyGauge(audit)
                Text("${audit.source} · ${audit.checksSource}\nChecks aren’t a guarantee of safety.", inset,
                    style = MaterialTheme.typography.bodySmall, color = Muted)
            }
            item {
                Row(inset.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AuditAction("Pay QR", "Solana Pay QR", Icons.Outlined.QrCode, SolanaViolet) {
                        pay = true
                        model.loadFiat()
                    }
                    AuditAction("Set alert", "Set Price Alert", Icons.Outlined.NotificationsNone, CautionAmber) {
                        setAlert = true
                    }
                    AuditAction("Pin widget", "Pin to Home Widget", Icons.Outlined.Widgets, GeckoLime) {
                        if (audit.stale) show("Refresh the audit before pinning a token.")
                        else widgetPicker = true
                    }
                }
            }
            if (audit.mint != USDC_MINT && audit.decimals in 0..19) {
                item(key = "exit:${audit.mint}:${wallet.address}") { ExitTest(model, audit, wallet.address, inset) }
            }
            item { Box(inset) { Checklist(audit) } }
            item { Box(inset) { HolderMap(audit) } }
            item { Box(inset) { TechnicalPanel(audit) } }
            item { Box(inset) { PriceChart(audit) } }
            item { Box(inset) { SwapPanel(host, model, wallet, audit) } }
            item { Text("Recent DEX trades", inset.padding(top = 6.dp), style = MaterialTheme.typography.titleLarge) }
            if (audit.trades.isEmpty()) item { Box(inset) { StatusPanel(Load.Idle, "No recent trades available.") } }
            items(audit.trades.take(12)) { trade ->
                Row(inset.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    val buy = trade.kind.equals("buy", true)
                    Box(Modifier.weight(.8f)) { Badge(trade.kind.uppercase(), if (buy) SolanaMint else RiskCoral) }
                    Metric("Size (USD)", compact(trade.volume), Modifier.weight(.9f))
                    Metric("Token price", price(trade.price), Modifier.weight(1.3f))
                }
            }
            item { Box(inset) { Attribution() } }
        }
    }
    if (widgetPicker && audit != null) {
        val watched = GeckoLensWidgetProvider.pins(host, WidgetKind.WATCH)
        fun pin(kind: WidgetKind, home: Boolean) {
            val pinned = GeckoLensWidgetProvider.pin(host, kind, audit, home)
            widgetPicker = false
            show(when {
                !home -> "Saved to your Radar watchlist."
                pinned -> "Saved. Confirm on your launcher if prompted."
                else -> "Saved. Add GeckoLens from your launcher’s widget picker."
            })
        }
        AlertDialog(onDismissRequest = { widgetPicker = false }, containerColor = Elevated,
            title = { Text("Pin ${audit.symbol}") }, text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    Text("Choose a home-screen widget. Copies of the same size share their pins.", color = Muted)
                    WidgetKind.entries.forEach { kind ->
                        val current = GeckoLensWidgetProvider.pins(host, kind)
                        val description = when (kind) {
                            WidgetKind.PIP -> "Price, score and alert shortcut"
                            WidgetKind.TIDE -> "Compact price and 24h move"
                            WidgetKind.WATCH -> "Last 3 pins · tap a row to audit"
                        }
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Raised)
                            .clickable { pin(kind, true) }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Image(painterResource(when (kind) {
                                WidgetKind.PIP -> R.drawable.pip
                                WidgetKind.TIDE -> R.drawable.tide
                                WidgetKind.WATCH -> R.drawable.radar
                            }), null, Modifier.size(48.dp))
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(kind.title, color = Ink, style = MaterialTheme.typography.titleMedium)
                                Text(description, color = Muted, style = MaterialTheme.typography.bodySmall)
                                if (current.isNotEmpty()) Text(current.joinToString(" · ") { it.symbol }, color = GeckoLime,
                                    maxLines = 1, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                    if (watched.size == 3 && watched.none { it.mint == audit.mint }) {
                        Text("Adding to Watchlist replaces ${watched.last().symbol} (${watched.last().tag}).", color = CautionAmber)
                    }
                }
            }, confirmButton = { TextButton(onClick = { pin(WidgetKind.WATCH, false) }) { Text("Save to Radar only") } },
            dismissButton = { TextButton(onClick = { widgetPicker = false }) { Text("Cancel") } })
    }
    if (pay) PayDialog(model, wallet.address) { pay = false }
    if (setAlert && audit != null) AlertDialogForm(audit, { setAlert = false }) {
        model.addAlert(it)
        setAlert = false
        if (Build.VERSION.SDK_INT >= 33 && host.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else show("Alert saved.")
    }
}

@Composable
private fun <T> comparisonData(mint: String?, fetch: suspend (String) -> T): Load<T> {
    if (mint == null) return Load.Idle
    return key(mint) {
        produceState<Load<T>>(Load.Loading) {
            value = try {
                Load.Ready(fetch(mint))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                Load.Error("Unavailable")
            }
        }.value
    }
}

@Composable
private fun RowScope.MintColumn(label: String, mint: String, name: String, symbol: String, audit: Audit?,
                                state: Load<MintProfile>, accent: Color) {
    val profile = (state as? Load.Ready)?.data
    val shape = RoundedCornerShape(20.dp)
    Column(Modifier.weight(1f).fillMaxHeight().clip(shape)
        .background(Brush.verticalGradient(listOf(accent.copy(.18f), Elevated, Elevated)))
        .border(1.dp, accent.copy(.42f), shape).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TokenMark(mint, symbol, audit?.imageUrl, Modifier.size(30.dp))
            Text(label, Modifier.padding(start = 7.dp), color = accent, style = MaterialTheme.typography.labelLarge)
        }
        Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
        SelectionContainer {
            Text(mint, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelSmall)
        }
        HorizontalDivider(color = Border)
        Metric("Liquidity", compact(audit?.liquidity))
        Metric("Holders", profile?.holders?.let { String.format(Locale.US, "%,d", it) } ?: "—")
        Metric("Top 10 share", (profile?.top10Pct ?: audit?.topHolders)?.let {
            if (it > 99.99 && it < 100) ">99.99%" else String.format(Locale.US, "%.2f%%", it)
        } ?: "—")
        Metric("Freeze authority", when {
            audit?.authoritiesVerified != true -> "Unknown"
            audit.freezeAuthority == null -> "Revoked"
            else -> "Active"
        })
        Metric("Project website", profile?.domain ?: if (profile == null) "—" else "Not provided")
        if (state is Load.Loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (audit != null) Text(if (audit.stale) "Last known · ${audit.source}" else audit.source,
            color = Muted, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun ExitTest(model: MainViewModel, audit: Audit, address: String?, inset: Modifier) {
    val sweep by model.sweep.collectAsStateWithLifecycle()
    val holding = (sweep as? Load.Ready)?.data?.takeIf { it.owner == address }?.holdings
        ?.find { it.mint == audit.mint && it.decimals == audit.decimals }
    val decimals = audit.decimals ?: return
    var amount by rememberSaveable(holding) { mutableStateOf(holding?.units ?: "") }
    val raw = runCatching {
        amount.toBigDecimal().movePointRight(decimals).toBigIntegerExact().toString()
    }.getOrNull()?.takeIf { (it.toULongOrNull() ?: 0uL) > 0uL }
    var request by remember { mutableIntStateOf(0) }
    var result by remember(amount) { mutableStateOf<Load<Quote>>(Load.Idle) }
    LaunchedEffect(amount, request) {
        if (request == 0 || raw == null) return@LaunchedEffect
        result = Load.Loading
        result = try {
            Load.Ready(model.exitQuote(audit.mint, raw))
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            Load.Error("No quote available. Try a smaller amount or refresh.")
        }
    }
    Panel(inset) {
        Text("Exit test", style = MaterialTheme.typography.titleMedium)
        Text("Would a sale route to USDC? Quote only. No order or signature.", color = Muted,
            style = MaterialTheme.typography.bodySmall)
        if (holding != null) {
            Text("Last sweep: ${holding.units} ${holding.symbol}", color = SolanaMint)
            if (holding.frozen) Text("Frozen balance included. A quote does not mean you can sell.", color = CautionAmber)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(10, 50, 100).forEach { part ->
                    val units = holding.amount.toBigInteger() * part.toBigInteger() / 100.toBigInteger()
                    OutlinedButton(enabled = units.signum() > 0, onClick = {
                        amount = units.toBigDecimal().movePointLeft(decimals).stripTrailingZeros().toPlainString()
                        request++
                    }) { Text("$part%") }
                }
            }
        }
        OutlinedTextField(amount, {
            val normalized = it.replace(',', '.')
            if (normalized.matches(Regex("[0-9]{0,20}(\\.[0-9]{0,19})?"))) {
                amount = normalized
                request = 0
            }
        }, label = { Text("Amount in ${audit.symbol}") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
        OutlinedButton(enabled = raw != null && result != Load.Loading, onClick = { request++ }) {
            Text(if (result == Load.Loading) "Checking…" else "Check exit quote")
        }
        when (val state = result) {
            is Load.Ready -> {
                val quote = state.data
                val usdc = quote.outAmount.toBigDecimal().movePointLeft(6).stripTrailingZeros().toPlainString()
                if (quote.isEstimate) {
                    Text("No Jupiter route confirmed · CoinGecko spot value ≈ $usdc USDC", color = CautionAmber)
                    Attribution()
                } else {
                    Text("$usdc USDC", style = MaterialTheme.typography.titleLarge, color = GeckoLime)
                    Text("Jupiter quote · ${quote.priceImpactPct?.let { "Impact ${percent(it * 100)}" } ?: "Impact unavailable"}")
                }
                Text("Snapshot only. A quote does not guarantee execution.", color = Muted, style = MaterialTheme.typography.bodySmall)
            }
            is Load.Error -> Text(state.message, color = CautionAmber)
            else -> Unit
        }
    }
}

@Composable
private fun RowScope.AuditAction(label: String, description: String, icon: ImageVector, color: Color, action: () -> Unit) {
    Column(Modifier.weight(1f).clip(RoundedCornerShape(19.dp)).background(Elevated)
        .clickable(onClick = action).padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Icon(icon, description, tint = color)
        Text(label, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun SafetyGauge(audit: Audit) {
    val color = riskColor(audit.risk)
    val score = remember(audit.mint) { Animatable(0f) }
    LaunchedEffect(audit.mint) {
        score.animateTo(audit.score.toFloat().coerceIn(0f, 100f), tween(850))
    }
    Box(Modifier.fillMaxWidth().height(200.dp)) {
        Canvas(Modifier.matchParentSize()) {
            drawRect(Brush.radialGradient(listOf(color.copy(alpha = .21f), Color.Transparent),
                Offset(size.width * .73f, size.height * .56f), size.height * .62f))
        }
        Row(Modifier.fillMaxSize().padding(horizontal = 19.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1.12f).height(181.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val radius = size.minDimension * .45f
                    drawCircle(color.copy(alpha = .07f), radius * .84f)
                    val start = 135f
                    val arc = 270f
                    repeat(50) { i ->
                        val angle = Math.toRadians((start + arc * i / 49).toDouble())
                        val direction = Offset(kotlin.math.cos(angle).toFloat(), kotlin.math.sin(angle).toFloat())
                        val active = (i * 2) < score.value
                        drawLine(if (active) color else Border, center + direction * (radius * .89f),
                            center + direction * radius, 3.dp.toPx(), StrokeCap.Round)
                    }
                    val angle = Math.toRadians((start + arc * score.value / 100f).toDouble())
                    val end = center + Offset(kotlin.math.cos(angle).toFloat(), kotlin.math.sin(angle).toFloat()) * radius * .95f
                    drawCircle(color.copy(alpha = .2f), 12.dp.toPx(), end)
                    drawCircle(color, 6.dp.toPx(), end)
                    drawCircle(Ink, 3.dp.toPx(), end)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Display(score.value.roundToInt().toString(), 39, color = color)
                    Text("out of 100", color = Muted, style = MaterialTheme.typography.labelSmall)
                }
                Text("Safety score", Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp),
                    style = MaterialTheme.typography.labelLarge)
            }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Pip(Modifier.size(132.dp), trigger = audit.mint,
                    reaction = if (audit.risk == RiskLevel.SAFE) Pose.WAVE else Pose.ALERT)
                Badge(audit.risk.label, color)
            }
        }
    }
}

@Composable
private fun Checklist(audit: Audit) {
    val pool = audit.topPool
    fun authority(value: String?) = if (!audit.authoritiesVerified) "Unverified" else if (value == null) "Revoked" else "Active"
    val age = pool?.createdAt?.let {
        runCatching { Duration.between(Instant.parse(it), Instant.now()).toHours().coerceAtLeast(0) }.getOrNull()
    }
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Shield, null, Modifier.size(21.dp), tint = GeckoLime)
            Spacer(Modifier.width(8.dp))
            Text("Security checklist", style = MaterialTheme.typography.titleMedium)
        }
        listOf(
            "Mint authority" to authority(audit.mintAuthority), "Freeze authority" to authority(audit.freezeAuthority),
            "Top-10 token accounts" to (audit.topHolders?.let { "${"%.2f".format(it)}%" } ?: "Unverified"),
            "Liquidity" to compact(audit.liquidity),
            "Pool age" to (age?.let { if (it < 24) "${it}h" else "${it / 24}d" } ?: "Unavailable"),
            "Buy / sell pressure" to (if (pool?.buys != null && pool.sells != null) "${pool.buys} / ${pool.sells} (24h)" else "Unavailable"),
        ).forEach { (name, value) ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(name, Modifier.weight(1f), color = Muted, style = MaterialTheme.typography.bodyMedium)
                val color = when (value) {
                    "Revoked" -> SolanaMint
                    "Active" -> RiskCoral
                    "Unverified", "Unavailable" -> CautionAmber
                    else -> Ink
                }
                Text(value, color = color, style = MaterialTheme.typography.labelLarge)
            }
        }
        PressureBar(pool?.buys, pool?.sells)
        if (audit.source.contains("DEX Screener")) {
            Text("Pool data: DEX Screener", color = Muted, style = MaterialTheme.typography.labelSmall)
        } else Attribution()
        audit.factors.forEach { Text(it, Modifier.fillMaxWidth().background(CautionAmber.copy(alpha = .08f), RoundedCornerShape(13.dp))
            .padding(11.dp), color = CautionAmber, style = MaterialTheme.typography.bodySmall) }
    }
}


@Composable
private fun HolderMap(audit: Audit) {
    val holders = audit.holders.take(10)
    if (holders.isEmpty()) return
    Panel {
        Text("Holder map", style = MaterialTheme.typography.titleMedium)
        Text("Largest token accounts by supply share. Accounts are not necessarily unique people.",
            color = Muted, style = MaterialTheme.typography.bodySmall)
        Canvas(Modifier.fillMaxWidth().height(126.dp)) {
            val maxPct = holders.maxOf { it.pct }.coerceAtLeast(0.01)
            holders.forEachIndexed { index, holder ->
                val columns = 5
                val row = index / columns
                val column = index % columns
                val center = Offset(
                    size.width * (column + .5f) / columns,
                    size.height * if (row == 0) .30f else .72f,
                )
                val radius = (8 + 25 * sqrt(holder.pct / maxPct)).dp.toPx()
                val color = when {
                    index == 0 && holder.pct >= 10 -> RiskCoral
                    holder.pct >= 5 -> CautionAmber
                    else -> if (index % 2 == 0) SolanaViolet else SolanaMint
                }
                drawCircle(color.copy(alpha = .18f), radius * 1.35f, center)
                drawCircle(color.copy(alpha = .88f), radius, center)
                drawCircle(Ink.copy(alpha = .32f), radius * .78f, center, style = Stroke(1.dp.toPx()))
            }
        }
        Row(Modifier.fillMaxWidth()) {
            holders.take(3).forEachIndexed { index, holder ->
                val account = holder.address?.let { "${it.take(4)}…${it.takeLast(4)}" } ?: "RPC account"
                Metric("#${index + 1}", String.format(Locale.US, "%.2f%% · %s", holder.pct, account), Modifier.weight(1f))
            }
        }
        audit.topHolders?.let {
            Text("Top ${holders.size} visible accounts hold ${String.format(Locale.US, "%.2f%%", it)} of supply.",
                color = if (it >= 25) CautionAmber else Muted, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun TechnicalPanel(audit: Audit) {
    val technical = audit.technical ?: return
    val biasColor = when (technical.bias) {
        "RISING" -> SolanaMint
        "FALLING" -> RiskCoral
        else -> CautionAmber
    }
    Panel {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("24h TA read", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Badge(technical.bias.lowercase().replaceFirstChar { it.uppercase() }, biasColor)
        }
        Row(Modifier.fillMaxWidth()) {
            Metric("Trend", percent(technical.trendPct), Modifier.weight(1f), changeColor(technical.trendPct))
            Metric("Support", price(technical.support), Modifier.weight(1f))
            Metric("Resistance", price(technical.resistance), Modifier.weight(1f))
        }
        Canvas(Modifier.fillMaxWidth().height(22.dp)) {
            val y = size.height / 2
            val barHeight = 5.dp.toPx()
            drawRect(Border, Offset(0f, y - barHeight / 2), Size(size.width, barHeight))
            drawRect(
                Brush.horizontalGradient(listOf(SolanaMint, CautionAmber, RiskCoral)),
                Offset(0f, y - barHeight / 2), Size(size.width, barHeight),
            )
            val marker = size.width * (technical.rangePosition / 100).coerceIn(0.0, 1.0).toFloat()
            drawCircle(Obsidian, 8.dp.toPx(), Offset(marker, y))
            drawCircle(Ink, 5.dp.toPx(), Offset(marker, y))
        }
        val position = when {
            technical.rangePosition <= 33 -> "near 24h support"
            technical.rangePosition >= 67 -> "near 24h resistance"
            else -> "inside the 24h range"
        }
        Text("Last close is $position · hourly volatility ${percent(technical.volatilityPct).removePrefix("+")}",
            color = Muted, style = MaterialTheme.typography.bodySmall)
        Text("Derived from CoinGecko OHLCV candles. Context only, not financial advice.", color = Muted,
            style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun PriceChart(audit: Audit) {
    var candles by rememberSaveable(audit.mint) { mutableStateOf(audit.candles.isNotEmpty()) }
    var selected by remember(audit.mint, candles) { mutableIntStateOf(-1) }
    val points = remember(audit, candles) {
        if (candles) audit.candles.map { it.close }
        else audit.trades.take(100).asReversed().mapNotNull { it.price }
    }
    Panel {
        Text("Price action", style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(candles, { candles = true }, { Text("24h OHLCV") })
            FilterChip(!candles, { candles = false }, { Text("Trade price") })
        }
        if (points.isEmpty()) Text("No prices available for this series.", color = Muted)
        else {
            val index = selected.takeIf { it in points.indices } ?: points.lastIndex
            val candle = audit.candles.getOrNull(index).takeIf { candles }
            Text(price(points[index]), style = MaterialTheme.typography.titleLarge)
            Attribution()
            val reveal = remember(points, candles) { Animatable(0f) }
            LaunchedEffect(reveal) { reveal.animateTo(1f, tween(680)) }
            val minimum = if (candles) audit.candles.minOf { it.low } else points.min()
            val maximum = if (candles) audit.candles.maxOf { it.high } else points.max()
            val range = maximum - minimum
            val tint = if (points.last() < points.first()) RiskCoral else SolanaMint
            fun inspect(x: Float, width: Int) {
                selected = (x / width * points.size).toInt().coerceIn(points.indices)
            }
            Canvas(Modifier.fillMaxWidth().height(158.dp)
                .pointerInput(points) { detectTapGestures { inspect(it.x, size.width) } }
                .pointerInput(points) { detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    inspect(change.position.x, size.width)
                } }) {
                val step = size.width / points.size
                fun x(i: Int) = (i + .5f) * step
                fun y(value: Double) = size.height *
                    if (range == 0.0) .5f else .91f - ((value - minimum) / range).toFloat() * .82f
                repeat(5) { i ->
                    val top = size.height * (.09f + .205f * i)
                    drawLine(Border, Offset(0f, top), Offset(size.width, top), 1.dp.toPx())
                }
                clipRect(right = size.width * reveal.value) {
                    if (candles) {
                        audit.candles.forEachIndexed { i, bar ->
                            val color = if (bar.close >= bar.open) SolanaMint else RiskCoral
                            drawLine(color, Offset(x(i), y(bar.low)), Offset(x(i), y(bar.high)), 1.dp.toPx())
                            val top = y(maxOf(bar.close, bar.open))
                            val height = (y(minOf(bar.close, bar.open)) - top).coerceAtLeast(1.dp.toPx())
                            drawRect(color, Offset(x(i) - step * .31f, top), Size(step * .62f, height))
                        }
                    } else {
                        val line = Path().apply {
                            moveTo(x(0), y(points.first()))
                            points.forEachIndexed { i, value -> lineTo(x(i), y(value)) }
                        }
                        val fill = Path().apply {
                            addPath(line)
                            lineTo(x(points.lastIndex), size.height)
                            lineTo(x(0), size.height)
                            close()
                        }
                        drawPath(fill, Brush.verticalGradient(listOf(tint.copy(alpha = .32f), Color.Transparent)))
                        drawPath(line, tint, style = Stroke(2.dp.toPx()))
                    }
                    val at = Offset(x(index), y(points[index]))
                    drawLine(Muted, Offset(at.x, 0f), Offset(at.x, size.height), 1.dp.toPx())
                    drawCircle(Ink.copy(alpha = .25f), 8.dp.toPx(), at)
                    drawCircle(Ink, 4.dp.toPx(), at)
                }
            }
            if (candle != null) {
                Row(Modifier.fillMaxWidth()) {
                    Metric("Open", price(candle.open), Modifier.weight(1f))
                    Metric("High", price(candle.high), Modifier.weight(1f))
                }
                Row(Modifier.fillMaxWidth()) {
                    Metric("Low", price(candle.low), Modifier.weight(1f))
                    Metric("Close", price(candle.close), Modifier.weight(1f))
                }
                Text("Volume  ${compact(candle.volume)}", style = MaterialTheme.typography.labelMedium)
            }
            Text("Tap or drag to inspect prices.", style = MaterialTheme.typography.labelSmall, color = Muted)
        }
    }
}

@Composable
private fun SwapPanel(host: ComponentActivity, model: MainViewModel, wallet: WalletUiState, audit: Audit) {
    val quote by model.quote.collectAsStateWithLifecycle()
    var amount by rememberSaveable(audit.mint) { mutableLongStateOf(50_000_000) }
    var review by rememberSaveable(audit.mint) { mutableStateOf(false) }
    LaunchedEffect(audit.mint, amount) { if (audit.mint != SOL_MINT) model.getQuote(audit.mint, amount) }
    val data = (quote as? Load.Ready)?.data?.takeIf { it.inAmount == amount.toString() && it.outputMint == audit.mint }
    val quantity = data?.outputLabel(audit.decimals, audit.symbol)
    Panel {
        Text("Jupiter quote", color = SolanaViolet, style = MaterialTheme.typography.titleMedium)
        if (audit.mint == SOL_MINT) Text("Choose a different token to quote against SOL.", color = Muted)
        else {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf(50_000_000L to "0.05", 100_000_000L to "0.1", 500_000_000L to "0.5").forEach { (value, label) ->
                    FilterChip(amount == value, { amount = value }, { Text("$label SOL", style = MaterialTheme.typography.labelMedium) }, modifier = Modifier.weight(1f))
                }
            }
            if (data == null) StatusPanel(quote, "Select an amount to request a quote.") { model.getQuote(audit.mint, amount) }
            else {
                Badge(if (data.isEstimate) "CoinGecko spot estimate · not executable" else "Live Jupiter quote", SolanaViolet)
                Text("≈ $quantity", fontWeight = FontWeight.Bold)
                if (data.isEstimate) Attribution()
                data.priceImpactPct?.let { Text("Price impact: ${percent(it * 100)}", color = Muted) }
                Text("Signs an off-chain proof of the displayed quote. It does not execute or authorize a swap.", color = Muted)
                SpringButton(onClick = { review = true }, enabled = wallet.address != null && !wallet.isLoading && !data.isEstimate) {
                    Text("Sign quote via Seeker/MWA")
                }
                if (wallet.address == null) TextButton(onClick = { model.connect(host) }, enabled = !wallet.isLoading) {
                    Text("Connect with Seeker")
                }
                if (!data.isEstimate && !audit.stale && !audit.registryStale && audit.identity != "DIFFERENT_MINT") {
                    OutlinedButton(onClick = {
                        val uri = android.net.Uri.parse("https://jup.ag/swap/SOL-${audit.mint}")
                        try {
                            host.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, uri))
                        } catch (_: android.content.ActivityNotFoundException) {
                            android.widget.Toast.makeText(host, "Install a browser to open Jupiter.", android.widget.Toast.LENGTH_SHORT).show()
                        }
                    }) { Text("Review swap on Jupiter ↗") }
                }
            }
        }
        wallet.message?.let { if (it.startsWith("Signature:") || it.startsWith("Failed:")) Text(it, color = Muted) }
    }
    if (review && data != null && !data.isEstimate) AlertDialog(
        onDismissRequest = { review = false },
        title = { Text("Sign Jupiter quote proof?") },
        text = { Text("Mainnet · ${BigDecimal.valueOf(amount, 9).stripTrailingZeros().toPlainString()} SOL → $quantity.\nMint: ${audit.mint}\nNo transaction or fees.") },
        dismissButton = { TextButton(onClick = { review = false }) { Text("Cancel") } },
        confirmButton = { Button(onClick = {
            review = false
            model.signMessage(host, "GeckoLens Jupiter quote proof\nChain: solana:mainnet\nWallet: ${wallet.address}\nInput: ${data.inAmount} lamports\nOutput: ${data.outAmount} base units\nMint: ${data.outputMint}\nTime: ${Instant.now()}\nThis proof does not authorize a transaction.")
        }) { Text("Sign proof") } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PayDialog(model: MainViewModel, address: String?, close: () -> Unit) {
    val rates by model.fiat.collectAsStateWithLifecycle()
    var currency by rememberSaveable { mutableStateOf("USD") }
    var fiat by rememberSaveable { mutableStateOf("5") }
    var recipient by rememberSaveable(address) { mutableStateOf(address.orEmpty()) }
    val rate = (rates as? Load.Ready)?.data?.solana?.get(currency.lowercase())
    val uri = rate?.let { solanaPayUri(recipient.trim(), fiat, it, currency) }
    val bitmap = remember(uri) { uri?.let { runCatching { QrGenerator.render(it).asImageBitmap() }.getOrNull() } }
    AlertDialog(
        onDismissRequest = close, title = { Text("Solana Pay QR") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(recipient, { recipient = it }, singleLine = true, label = { Text("Recipient Solana address") })
                OutlinedTextField(fiat, { fiat = it }, singleLine = true, label = { Text("Amount ($currency)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf("USD", "EUR", "INR", "GBP", "JPY").forEach {
                        FilterChip(currency == it, { currency = it }, { Text(it) })
                    }
                }
                if (bitmap != null) {
                    Image(bitmap, "Solana Pay payment QR", Modifier.size(175.dp).align(Alignment.CenterHorizontally))
                    Text("${uri?.substringAfter("amount=")?.substringBefore('&')} SOL", color = Muted)
                    Attribution()
                } else if (rates is Load.Ready) Text("Enter a valid recipient and positive amount.", color = Muted)
                else StatusPanel(rates, "Fiat conversion unavailable.") { model.loadFiat() }
            }
        },
        confirmButton = { TextButton(onClick = close) { Text("Close") } },
    )
}

@Composable
private fun AlertDialogForm(audit: Audit, close: () -> Unit, onAdd: (PriceAlert) -> Unit) {
    val watch = audit.watchAlert()
    var metric by rememberSaveable { mutableStateOf(if (watch != null) AlertMetric.WATCH else AlertMetric.PRICE_ABOVE) }
    var value by rememberSaveable { mutableStateOf("") }
    val target = value.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0 }
    AlertDialog(
        onDismissRequest = close, title = { Text("Set ${audit.symbol} alert") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                FilterChip(metric == AlertMetric.WATCH, { metric = AlertMetric.WATCH }, { Text("Mint Watch") }, enabled = watch != null)
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    AlertMetric.entries.filterNot { it == AlertMetric.WATCH }.forEach { FilterChip(metric == it, { metric = it }, { Text(it.label) }) }
                }
                if (metric == AlertMetric.WATCH) {
                    Text("Notify once if any of these change:", fontWeight = FontWeight.Bold)
                    if (watch?.permissions != null) Text("• Mint or freeze authority")
                    if (watch != null && watch.target > 0) Text("• Liquidity falls 20% from ${compact(watch.target)} on the same top pool and feed")
                    Text("Pip also checks a roughly $10 Jupiter exit quote when triggered.", color = Muted)
                } else OutlinedTextField(value, { value = it }, label = { Text("Target (USD)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                Text("Checked every minute in-app. Android schedules background checks about every 15 minutes and may delay them.", color = Muted)
            }
        }, dismissButton = { TextButton(onClick = close) { Text("Cancel") } },
        confirmButton = {
            val alert = if (metric == AlertMetric.WATCH) watch else target?.let { PriceAlert(audit.mint, audit.symbol, it, metric) }
            Button(onClick = { alert?.let(onAdd) }, enabled = alert != null) { Text("Save alert") }
        },
    )
}
