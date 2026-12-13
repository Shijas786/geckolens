package com.geckolens.ui

import android.Manifest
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.geckolens.MainViewModel
import com.geckolens.WalletUiState
import com.geckolens.data.*
import com.geckolens.ui.theme.*
import com.geckolens.util.FeedbackEngine
import com.geckolens.util.QrGenerator
import com.geckolens.util.solanaPayUri
import java.math.BigDecimal
import java.time.Duration
import java.time.Instant
import kotlin.math.roundToInt

@Composable
internal fun AuditScreen(
    modifier: Modifier, host: ComponentActivity, model: MainViewModel, wallet: WalletUiState,
    state: Load<Audit>, retry: () -> Unit, show: (String) -> Unit,
) {
    val audit = (state as? Load.Ready)?.data
    LaunchedEffect(audit?.mint) {
        if (audit != null) FeedbackEngine.play(host, audit.risk)
    }
    var pay by rememberSaveable(audit?.mint) { mutableStateOf(false) }
    var setAlert by rememberSaveable(audit?.mint) { mutableStateOf(false) }
    val pinned by model.pinned.collectAsStateWithLifecycle()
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
                    TokenMark(audit.mint, audit.symbol, Modifier.size(49.dp))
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
                    if (collision) audit.matches.forEach { match ->
                        SelectionContainer {
                            Text(match.mint, Modifier.padding(top = 6.dp), color = Ink, style = MaterialTheme.typography.bodySmall)
                        }
                        TextButton(onClick = { model.openAudit(match.mint) }) {
                            Text("Inspect listed ${match.symbol}  →")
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
                    val pinnedHere = pinned == audit.mint
                    AuditAction(if (pinnedHere) "Update" else "Pin widget",
                        if (pinnedHere) "Update Home Widget" else "Pin to Home Widget",
                        Icons.Outlined.Widgets, GeckoLime) {
                        if (audit.stale) show("Refresh the audit before pinning a token.")
                        else {
                            val requested = model.pinToken(audit)
                            show(if (requested) "Widget updated or awaiting launcher confirmation." else "Saved. Add GeckoLens from your launcher’s widget picker.")
                        }
                    }
                }
            }
            item { Box(inset) { Checklist(audit) } }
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
                val reaction = remember(audit.mint) { Animatable(0f) }
                LaunchedEffect(audit.mint) { reaction.animateTo(1f, tween(1050)) }
                Pip(Modifier.size(132.dp).graphicsLayer {
                    val wave = kotlin.math.sin(reaction.value * 4 * Math.PI).toFloat() * (1f - reaction.value)
                    when (audit.risk) {
                        RiskLevel.HIGH_RISK -> translationX = 14.dp.toPx() * wave
                        RiskLevel.CAUTION -> rotationZ = wave * 20f
                        RiskLevel.SAFE -> translationY = -24.dp.toPx() * kotlin.math.abs(wave)
                    }
                })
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
        audit.factors.forEach { Text(it, Modifier.fillMaxWidth().background(CautionAmber.copy(alpha = .08f), RoundedCornerShape(13.dp))
            .padding(11.dp), color = CautionAmber, style = MaterialTheme.typography.bodySmall) }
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
    val output = data?.outAmount?.toBigDecimalOrNull()?.let { amountOut ->
        audit.decimals?.let { amountOut.movePointLeft(it).stripTrailingZeros().toPlainString() }
    }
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
                Text(if (output == null) "${data.outAmount} base units" else "≈ $output ${audit.symbol}", fontWeight = FontWeight.Bold)
                data.priceImpactPct?.let { Text("Price impact: ${percent(it)}", color = Muted) }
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
        text = { Text("Mainnet · ${BigDecimal.valueOf(amount, 9).stripTrailingZeros().toPlainString()} SOL → ${output ?: data.outAmount} ${audit.symbol}. No transaction or fees.") },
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
                    Text("${uri?.substringAfter("amount=")?.substringBefore('&')} SOL · CoinGecko conversion", color = Muted)
                } else if (rates is Load.Ready) Text("Enter a valid recipient and positive amount.", color = Muted)
                else StatusPanel(rates, "Fiat conversion unavailable.") { model.loadFiat() }
            }
        },
        confirmButton = { TextButton(onClick = close) { Text("Close") } },
    )
}

@Composable
private fun AlertDialogForm(audit: Audit, close: () -> Unit, onAdd: (PriceAlert) -> Unit) {
    var metric by rememberSaveable { mutableStateOf(AlertMetric.PRICE_ABOVE) }
    var value by rememberSaveable { mutableStateOf("") }
    val target = value.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0 }
    AlertDialog(
        onDismissRequest = close, title = { Text("Set ${audit.symbol} alert") },
        text = {
            Column {
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    AlertMetric.entries.forEach { FilterChip(metric == it, { metric = it }, { Text(it.label) }) }
                }
                OutlinedTextField(value, { value = it }, label = { Text("Target (USD)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                Text("Checked every minute in-app. Android schedules background checks about every 15 minutes and may delay them.", color = Muted)
            }
        }, dismissButton = { TextButton(onClick = close) { Text("Cancel") } },
        confirmButton = { Button(onClick = { target?.let { onAdd(PriceAlert(audit.mint, audit.symbol, it, metric)) } },
            enabled = target != null) { Text("Save alert") } },
    )
}
