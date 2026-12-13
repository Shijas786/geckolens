package com.geckolens.ui

import android.content.ClipData
import android.content.ClipboardManager
import androidx.activity.ComponentActivity
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.geckolens.MainViewModel
import com.geckolens.R
import com.geckolens.WalletUiState
import com.geckolens.data.*
import com.geckolens.ui.theme.*
import com.geckolens.util.QrGenerator
import java.math.BigDecimal
import java.util.Locale
import java.util.UUID

private fun usd(value: BigDecimal?): String = when {
    value == null -> "—"
    value.signum() > 0 && value < BigDecimal("0.01") -> "<$0.01"
    else -> String.format(Locale.US, "$%,.2f", value)
}

private fun signedUsd(value: Double): String {
    val absolute = String.format(Locale.US, "$%,.2f", kotlin.math.abs(value))
    return (if (value < 0) "-" else "+") + absolute
}

@Composable
internal fun ConnectedWallet(
    address: String, host: ComponentActivity, model: MainViewModel, wallet: WalletUiState, show: (String) -> Unit,
) {
    val seeker by model.seeker.collectAsStateWithLifecycle()
    val sweep by model.sweep.collectAsStateWithLifecycle()
    val rates by model.walletPrices.collectAsStateWithLifecycle()
    LaunchedEffect(address) { model.refreshWallet() }
    val status = (seeker as? Load.Ready)?.data
    val checked = (sweep as? Load.Ready)?.data?.takeIf { it.owner == address }
    val prices = (rates as? Load.Ready)?.data
    val assets = remember(status, prices, checked) { walletAssets(status, prices, checked) }
    val loading = seeker is Load.Loading || sweep is Load.Loading || rates is Load.Loading
    var hidden by rememberSaveable { mutableStateOf(false) }
    var details by rememberSaveable { mutableStateOf(false) }
    var disconnect by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 19.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Display("Wallet", 30, Modifier.weight(1f))
            Row(Modifier.background(SolanaMint.copy(.1f), CircleShape).padding(horizontal = 11.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(7.dp).background(SolanaMint, CircleShape))
                Text(if (status?.hasSgt == true) "Seeker verified" else "Connected",
                    Modifier.padding(start = 7.dp), color = SolanaMint, style = MaterialTheme.typography.labelMedium)
            }
            IconButton(onClick = model::refreshWallet, enabled = !loading) {
                if (loading) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                else Icon(Icons.Outlined.Refresh, "Refresh balances")
            }
        }
        val values = assets.mapNotNull { it.value }
        val partial = status == null || checked == null || checked.total > checked.holdings.size || values.size < assets.size
        val total = if (loading || values.isEmpty() || (partial && values.all { it.signum() == 0 })) null
            else values.reduce(BigDecimal::add)
        val valued = assets.filter { it.value?.signum() == 1 }
        var previousTotal = 0.0
        var moveTotal = 0.0
        valued.forEach { asset ->
            val value = asset.value?.toDouble()
            val change = asset.change
            if (value != null && change != null && change.isFinite() && change > -100) {
                val previous = value / (1 + change / 100)
                previousTotal += previous
                moveTotal += value - previous
            }
        }
        val moveUsd = if (!loading && previousTotal > 0) moveTotal else null
        val movePct = moveUsd?.let { it / previousTotal * 100 }
        val movePartial = valued.any { it.change == null || it.change?.isFinite() != true || (it.change ?: 0.0) <= -100 }
        BalanceCard(address, total, moveUsd, movePct, partial || movePartial, loading, hidden, { hidden = !hidden }, { details = true })
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(onClick = {
                model.signMessage(host, "GeckoLens wallet verification\nWallet: $address\nNonce: ${UUID.randomUUID()}\nThis message does not authorize a transaction.")
            }, enabled = !wallet.isLoading, modifier = Modifier.weight(1.2f).heightIn(min = 48.dp),
                contentPadding = PaddingValues(horizontal = 10.dp)) {
                Icon(Icons.Outlined.Draw, null, Modifier.size(19.dp))
                Text("Sign message", Modifier.padding(start = 7.dp), fontWeight = FontWeight.Bold)
            }
            OutlinedButton(onClick = { disconnect = true }, enabled = !wallet.isLoading,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp), contentPadding = PaddingValues(horizontal = 8.dp),
                border = BorderStroke(1.dp, Border), colors = ButtonDefaults.outlinedButtonColors(contentColor = Ink)) {
                Icon(Icons.Outlined.LinkOff, null, Modifier.size(19.dp))
                Text("Disconnect", Modifier.padding(start = 6.dp))
            }
        }
        wallet.message?.let {
            SelectionContainer { Text(it, color = Muted, style = MaterialTheme.typography.bodySmall) }
        }
        Row(Modifier.padding(top = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Assets", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            Attribution()
        }
        if (assets.isNotEmpty()) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(25.dp)).background(Elevated)) {
                assets.forEachIndexed { index, asset ->
                    if (index > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = Border)
                    AssetRow(asset, hidden, open = { model.openAudit(asset.mint) })
                }
            }
        }
        val warnings = buildList {
            if (seeker is Load.Error) add("SOL and Seeker balances unavailable.")
            if (sweep is Load.Error) add("Token balances unavailable.")
            if (rates is Load.Error) add("Live prices unavailable.")
            if (checked?.stale == true) add("Using a cached token list.")
            if (checked != null && checked.total > checked.holdings.size) add("Showing ${checked.holdings.size} of ${checked.total} token mints.")
        }
        if (warnings.isNotEmpty()) Text(warnings.joinToString(" "), color = CautionAmber, style = MaterialTheme.typography.bodySmall)
        if (checked != null) {
            val conflicts = checked.holdings.count { it.status == "DIFFERENT_MINT" }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(if (conflicts > 0) Icons.Outlined.WarningAmber else Icons.Outlined.Radar, null,
                    tint = if (conflicts > 0) CautionAmber else SolanaViolet, modifier = Modifier.size(21.dp))
                Text(when {
                    conflicts > 0 -> "$conflicts ticker ${if (conflicts == 1) "conflict" else "conflicts"} · Tap a token to compare"
                    checked.total == 0 -> "No other token balances found"
                    else -> "${checked.holdings.size} mints checked · Tap a token to audit"
                }, Modifier.padding(start = 8.dp), color = if (conflicts > 0) CautionAmber else Muted,
                    style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
    if (details) AddressDialog(address, onDismiss = { details = false }) {
        host.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("Solana address", address))
        details = false
        if (android.os.Build.VERSION.SDK_INT < 33) show("Address copied")
    }
    if (disconnect) AlertDialog(onDismissRequest = { disconnect = false },
        title = { Text("Disconnect wallet?") }, text = { Text("GeckoLens will stop showing balances for this address.") },
        confirmButton = { TextButton(onClick = { disconnect = false; model.disconnect() }) { Text("Disconnect") } },
        dismissButton = { TextButton(onClick = { disconnect = false }) { Text("Cancel") } })
}

@Composable
private fun BalanceCard(address: String, total: BigDecimal?, moveUsd: Double?, movePct: Double?, partial: Boolean,
                        loading: Boolean, hidden: Boolean, toggle: () -> Unit, details: () -> Unit) {
    val shape = RoundedCornerShape(29.dp)
    Box(Modifier.fillMaxWidth().clip(shape)
        .background(Brush.linearGradient(listOf(Color(0xFF5637A0), Color(0xFF382268), Color(0xFF15384B))))
        .border(1.dp, Color.White.copy(.17f), shape)) {
        Canvas(Modifier.matchParentSize()) {
            val center = Offset(size.width * .82f, size.height * .36f)
            drawCircle(Brush.radialGradient(listOf(Color(0x885FAAFF), Color.Transparent), center, size.height * .75f),
                size.height * .75f, center)
            repeat(9) { drawCircle(Ink.copy(.09f), (45 + 12 * it).dp.toPx(), center, style = Stroke(1.dp.toPx())) }
        }
        Column(Modifier.padding(start = 18.dp, end = 12.dp, top = 6.dp, bottom = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(bottom = 14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("USD balance", style = MaterialTheme.typography.labelLarge, color = Color(0xFFE6DBFF))
                        IconButton(onClick = toggle) {
                            Icon(if (hidden) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                if (hidden) "Show balances" else "Hide balances", Modifier.size(19.dp))
                        }
                    }
                    val amount = if (hidden) "••••••" else usd(total)
                    Text(amount, Modifier.animateContentSize(),
                        fontSize = when { amount.length < 10 -> 39.sp; amount.length < 14 -> 27.sp; else -> 19.sp },
                        fontWeight = FontWeight.Black, letterSpacing = (-1).sp, lineHeight = 44.sp)
                    if (moveUsd != null && movePct != null) {
                        Text(if (hidden) "24h ••••" else "24h ${signedUsd(moveUsd)} (${percent(movePct)})",
                            color = changeColor(moveUsd), style = MaterialTheme.typography.labelLarge)
                    }
                    Text(when {
                        loading -> "Updating balances…"
                        partial -> "Estimated · some assets unavailable"
                        else -> "Solana mainnet"
                    }, color = Color(0xFFE6DBFF), style = MaterialTheme.typography.bodySmall)
                }
                Image(painterResource(R.drawable.satchel), null, Modifier.size(110.dp))
            }
            HorizontalDivider(color = Ink.copy(.16f))
            Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = details).heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.QrCode2, "View wallet address", tint = GeckoLime)
                Text("${address.take(7)}…${address.takeLast(7)}", Modifier.weight(1f).padding(start = 9.dp),
                    style = MaterialTheme.typography.labelLarge)
                Text("Address", color = Ink, style = MaterialTheme.typography.labelMedium)
                Icon(Icons.Outlined.ChevronRight, null)
            }
        }
    }
}

@Composable
private fun AssetRow(asset: WalletAsset, hidden: Boolean, open: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = open).padding(horizontal = 14.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        TokenMark(asset.mint, asset.symbol, asset.image, Modifier.size(40.dp))
        Column(Modifier.weight(1.35f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(asset.symbol, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (asset.holding == null || asset.mint == SKR_MINT || asset.holding.status == "LISTED") {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(price(asset.price), color = Muted, style = MaterialTheme.typography.bodySmall)
                    asset.change?.let { Text(percent(it), color = changeColor(it), style = MaterialTheme.typography.bodySmall) }
                }
            } else {
                Text("${asset.mint.take(5)}…${asset.mint.takeLast(5)}", color = Muted, style = MaterialTheme.typography.bodySmall)
                val collision = asset.holding.status == "DIFFERENT_MINT"
                Text(when (asset.holding.status) {
                    "LISTED" -> "Listed mint"
                    "DIFFERENT_MINT" -> "Different mint"
                    "UNLISTED" -> "Not listed"
                    else -> "Unknown"
                }, color = if (collision) CautionAmber else Muted, style = MaterialTheme.typography.labelSmall)
            }
            if (asset.holding?.frozen == true) Text("Frozen account", color = CautionAmber, style = MaterialTheme.typography.labelSmall)
        }
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(if (hidden) "••••" else usd(asset.value), style = MaterialTheme.typography.titleMedium)
            Text(if (hidden) "••••" else "${asset.units} ${asset.symbol}", color = Muted, style = MaterialTheme.typography.bodySmall)
        }
        Icon(Icons.Outlined.ChevronRight, null, Modifier.size(16.dp), tint = Muted)
    }
}

@Composable
private fun AddressDialog(address: String, onDismiss: () -> Unit, copy: () -> Unit) {
    val qr = remember(address) { QrGenerator.render(address).asImageBitmap() }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Solana address") },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Image(qr, "Public wallet address", Modifier.size(210.dp).clip(RoundedCornerShape(18.dp)))
                SelectionContainer { Text(address) }
            }
        }, confirmButton = { Button(onClick = copy) { Text("Copy address") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } })
}
