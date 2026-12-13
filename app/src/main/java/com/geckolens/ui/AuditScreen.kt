package com.geckolens.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
    var pay by rememberSaveable(audit?.mint) { mutableStateOf(false) }
    var setAlert by rememberSaveable(audit?.mint) { mutableStateOf(false) }
    val pinned by model.pinned.collectAsStateWithLifecycle()
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        show(if (granted) "Alert saved." else "Alert saved. Enable notifications to receive it.")
    }
    LazyColumn(modifier, contentPadding = PaddingValues(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { model.closeAudit() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Close audit") }
                Eyebrow("TOKEN AUDIT")
            }
        }
        if (audit == null) item { StatusPanel(state, "No token selected.", retry) }
        if (audit != null) {
            item {
                PageHeading("ON-CHAIN RISK REPORT", "${audit.symbol} · ${audit.name}", audit.mint)
            }
            item { SafetyGauge(audit) }
            item { Checklist(audit) }
            item { PriceChart(audit) }
            item { SwapPanel(host, model, wallet, audit) }
            item {
                Panel {
                    Eyebrow("ACTIONS")
                    OutlinedButton(onClick = { pay = true; model.loadFiat() }, modifier = Modifier.fillMaxWidth()) { Text("Solana Pay QR") }
                    OutlinedButton(onClick = { setAlert = true }, modifier = Modifier.fillMaxWidth()) { Text("Set Price Alert") }
                    OutlinedButton(onClick = {
                        val requested = model.pinToken(audit)
                        show(if (requested) "Widget updated or awaiting launcher confirmation." else "Saved. Add GeckoLens from your launcher’s widget picker.")
                    }, modifier = Modifier.fillMaxWidth()) { Text(if (pinned == audit.mint) "Update Home Widget" else "Pin to Home Widget") }
                }
            }
            item { Eyebrow("RECENT DEX TRADES") }
            if (audit.trades.isEmpty()) item { StatusPanel(Load.Idle, "No recent trades available.") }
            items(audit.trades.take(12)) { trade ->
                Panel {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        val buy = trade.kind.equals("buy", true)
                        Badge(trade.kind.uppercase(), if (buy) SolanaMint else RiskCoral)
                        Metric("Size (USD)", compact(trade.volume))
                        Metric("Token price", price(trade.price))
                    }
                }
            }
            item { Attribution() }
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
private fun SafetyGauge(audit: Audit) {
    val context = LocalContext.current
    val color = riskColor(audit.risk)
    var target by remember(audit.mint) { mutableFloatStateOf(0f) }
    val score = animateFloatAsState(target, spring(dampingRatio = .82f, stiffness = Spring.StiffnessVeryLow), label = "Safety score")
    val sparks = rememberInfiniteTransition(label = "Safety sparks").animateFloat(
        0f, 1f, infiniteRepeatable(tween(3400, easing = LinearEasing)), label = "Spark phase",
    )
    LaunchedEffect(audit.mint) {
        target = audit.score.toFloat().coerceIn(0f, 100f)
        FeedbackEngine.play(context, audit.risk)
    }
    Panel {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Eyebrow("SAFETY SCORE")
            Badge(audit.risk.label, color)
        }
        Box(Modifier.fillMaxWidth().height(147.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(147.dp)) {
                val stroke = 10.dp.toPx()
                val top = Offset(stroke, stroke)
                val bounds = Size(size.width - 2 * stroke, size.height - 2 * stroke)
                val sweep = 2.6f * score.value.coerceIn(0f, 100f)
                drawCircle(Brush.radialGradient(listOf(color.copy(alpha = .17f), Color.Transparent), center,
                    size.minDimension / 2))
                drawArc(Border, 140f, 260f, false, top, bounds, style = Stroke(stroke, cap = StrokeCap.Round))
                if (sweep > 0f) {
                    drawArc(color.copy(alpha = .19f), 140f, sweep, false, top, bounds,
                        style = Stroke(stroke * 1.65f, cap = StrokeCap.Round))
                    drawArc(color, 140f, sweep, false, top, bounds, style = Stroke(stroke, cap = StrokeCap.Round))
                    repeat(9) { index ->
                        val phase = (sparks.value + index / 9f) % 1f
                        val angle = Math.toRadians((140f + sweep * phase).toDouble())
                        val distance = bounds.width / 2 + 7.dp.toPx() + (index % 3).dp.toPx()
                        val point = center + Offset(kotlin.math.cos(angle).toFloat() * distance, kotlin.math.sin(angle).toFloat() * distance)
                        drawCircle(color.copy(alpha = (1f - phase) * .6f), (1f + index % 2 * .55f).dp.toPx(), point)
                    }
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(score.value.roundToInt().coerceIn(0, 100).toString(), color = color, fontSize = 39.sp, fontWeight = FontWeight.Bold)
                Text("out of 100", color = Muted, style = MaterialTheme.typography.labelSmall)
            }
        }
        Row(Modifier.fillMaxWidth()) {
            Metric("Token price", price(audit.price), Modifier.weight(1f))
            Metric("24h change", percent(audit.change), Modifier.weight(1f), changeColor(audit.change))
            Metric("Liquidity", compact(audit.liquidity), Modifier.weight(1f))
        }
        Text("A market and on-chain risk snapshot, not a guarantee of safety.", color = Muted, style = MaterialTheme.typography.bodySmall)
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
        Eyebrow("SECURITY CHECKLIST")
        listOf(
            "Mint authority" to authority(audit.mintAuthority), "Freeze authority" to authority(audit.freezeAuthority),
            "Top-10 token accounts" to (audit.topHolders?.let { "${"%.2f".format(it)}%" } ?: "Unverified"),
            "Liquidity" to compact(audit.liquidity),
            "Pool age" to (age?.let { if (it < 24) "${it}h" else "${it / 24}d" } ?: "Unavailable"),
            "Buy / sell pressure" to (if (pool?.buys != null && pool.sells != null) "${pool.buys} / ${pool.sells} (24h)" else "Unavailable"),
        ).forEach { (name, value) ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(name, color = Muted)
                Text(value, color = if (value == "Active") RiskCoral else Ink)
            }
        }
        PressureBar(pool?.buys, pool?.sells)
        audit.factors.forEach { Text("• $it", color = CautionAmber, style = MaterialTheme.typography.bodySmall) }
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
        Eyebrow("PRICE ACTION")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(candles, { candles = true }, { Text("24h OHLCV") })
            FilterChip(!candles, { candles = false }, { Text("Trade price") })
        }
        if (points.isEmpty()) Text("No prices available for this series.", color = Muted)
        else {
            val index = selected.takeIf { it in points.indices } ?: points.lastIndex
            val candle = audit.candles.getOrNull(index).takeIf { candles }
            Text(price(points[index]), fontWeight = FontWeight.Bold)
            if (candle != null) {
                Text("O ${price(candle.open)}  H ${price(candle.high)}  L ${price(candle.low)}", color = Muted)
                Text("C ${price(candle.close)}  •  Vol ${compact(candle.volume)}", color = Muted)
            }
            Canvas(Modifier.fillMaxWidth().height(126.dp).background(Obsidian)
                .pointerInput(points) { detectTapGestures { selected = ((it.x / size.width) * points.lastIndex).roundToInt().coerceIn(points.indices) } }) {
                val minimum = points.min()
                val range = (points.max() - minimum).takeIf { it > 0 } ?: 1.0
                val offsets = points.mapIndexed { i, value ->
                    Offset(size.width * i / points.lastIndex.coerceAtLeast(1), size.height * (0.87f - (value - minimum).toFloat() / range.toFloat() * .74f))
                }
                val line = Path().apply {
                    moveTo(offsets[0].x, offsets[0].y)
                    offsets.drop(1).forEach { lineTo(it.x, it.y) }
                }
                val fill = Path().apply {
                    addPath(line); lineTo(offsets.last().x, size.height); lineTo(offsets[0].x, size.height); close()
                }
                drawPath(fill, Brush.verticalGradient(listOf(SolanaMint.copy(alpha = .38f), Obsidian)))
                drawPath(line, SolanaMint, style = Stroke(2.dp.toPx()))
                drawLine(Border, Offset(offsets[index].x, 0f), Offset(offsets[index].x, size.height))
                drawCircle(SolanaMint, 4.dp.toPx(), offsets[index])
            }
            Text("Tap chart to inspect a price point.", style = MaterialTheme.typography.labelSmall, color = Muted)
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
        Eyebrow("JUPITER SWAP & MWA SIGN", SolanaViolet)
        if (audit.mint == SOL_MINT) Text("Choose a different token to quote against SOL.", color = Muted)
        else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(50_000_000L to "0.05", 100_000_000L to "0.1", 500_000_000L to "0.5").forEach { (value, label) ->
                    FilterChip(amount == value, { amount = value }, { Text("$label SOL") })
                }
            }
            if (data == null) StatusPanel(quote, "Select an amount to request a quote.") { model.getQuote(audit.mint, amount) }
            else {
                Badge(if (data.isEstimate) "CoinGecko spot estimate · not executable" else "Live Jupiter quote", SolanaViolet)
                Text(if (output == null) "${data.outAmount} base units" else "≈ $output ${audit.symbol}", fontWeight = FontWeight.Bold)
                data.priceImpactPct?.let { Text("Price impact: ${percent(it)}", color = Muted) }
                Text("Signs an off-chain proof of the displayed quote. It does not execute or authorize a swap.", color = Muted)
                SpringButton(onClick = { review = true }, enabled = wallet.address != null && !wallet.isLoading && !data.isEstimate) {
                    Text("Sign Swap via Seeker/MWA")
                }
                if (wallet.address == null) Text("Connect a wallet from the Wallet tab.", color = Muted)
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
                Text("Checked while GeckoLens is open.", color = Muted)
            }
        }, dismissButton = { TextButton(onClick = close) { Text("Cancel") } },
        confirmButton = { Button(onClick = { target?.let { onAdd(PriceAlert(audit.mint, audit.symbol, it, metric)) } },
            enabled = target != null) { Text("Save alert") } },
    )
}
