package com.geckolens.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil.compose.AsyncImage
import coil.request.ImageRequest
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.geckolens.data.ATTRIBUTION
import com.geckolens.data.Load
import com.geckolens.data.RiskLevel
import com.geckolens.ui.theme.*
import java.util.Locale

internal val riskColor: (RiskLevel) -> Color = {
    when (it) {
        RiskLevel.SAFE -> SolanaMint
        RiskLevel.CAUTION -> CautionAmber
        RiskLevel.HIGH_RISK -> RiskCoral
    }
}

internal fun price(value: Double?): String = value?.let {
    val places = if (it >= 1) 2 else 10
    val formatted = String.format(Locale.US, "%,.${places}f", it)
    "$" + if (places == 2) formatted else formatted.trimEnd('0').trimEnd('.')
} ?: "—"

internal fun percent(value: Double?) = value?.let { String.format(Locale.US, "%+.2f%%", it) } ?: "—"
internal fun compact(value: Double?): String = when {
    value == null -> "—"
    value >= 1e9 -> String.format(Locale.US, "$%.2fB", value / 1e9)
    value >= 1e6 -> String.format(Locale.US, "$%.2fM", value / 1e6)
    value >= 1e3 -> String.format(Locale.US, "$%.2fK", value / 1e3)
    else -> price(value)
}
internal fun changeColor(value: Double?) = when {
    value == null -> Muted
    value < 0 -> RiskCoral
    else -> SolanaMint
}

@Composable
internal fun Badge(label: String, color: Color = SolanaMint) {
    Text(label, color = color, style = MaterialTheme.typography.labelMedium,
        modifier = Modifier.background(color.copy(alpha = .115f), CircleShape)
            .padding(horizontal = 10.dp, vertical = 4.dp))
}

@Composable
internal fun Attribution() = Text(ATTRIBUTION, color = Muted, style = MaterialTheme.typography.labelSmall)

@Composable
internal fun TokenMark(seed: String, symbol: String, imageUrl: String?, modifier: Modifier = Modifier.size(43.dp)) {
    val colors = listOf(SolanaViolet, SolanaMint, RiskCoral, CautionAmber, GeckoLime, Color(0xFF7BD4FF))
    val tint = colors[Math.floorMod(seed.hashCode(), colors.size)]
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val radius = size.minDimension / 2
            drawCircle(Brush.linearGradient(listOf(Ink, tint, tint.copy(alpha = .65f)),
                -center, center * 2f))
            drawCircle(Obsidian.copy(alpha = .24f), radius * .81f, style = Stroke(1.dp.toPx()))
            drawCircle(Ink.copy(alpha = .55f), radius * .07f, center - Offset(radius * .55f, radius * .55f))
        }
        val initial = symbol.firstOrNull { it.isLetterOrDigit() }?.uppercaseChar() ?: '?'
        Text(initial.toString(), color = Obsidian, fontFamily = Dash, fontSize = 18.sp, maxLines = 1)
        if (imageUrl != null) {
            val context = LocalContext.current
            var loaded by remember(seed, imageUrl) { mutableStateOf(false) }
            val request = remember(context, seed, imageUrl) {
                ImageRequest.Builder(context).data(imageUrl)
                    .memoryCacheKey("$seed:$imageUrl").crossfade(160).build()
            }
            AsyncImage(request, contentDescription = null,
                modifier = Modifier.fillMaxSize(.93f).clip(CircleShape)
                    .background(if (loaded) Elevated else Color.Transparent),
                contentScale = ContentScale.Crop,
                onSuccess = { loaded = true }, onError = { loaded = false })
        }
    }
}

@Composable
internal fun Panel(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(24.dp)
    val colors = CardDefaults.cardColors(containerColor = Elevated)
    val style = modifier.fillMaxWidth()
    val body: @Composable () -> Unit = {
        Column(Modifier.padding(17.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
    }
    if (onClick == null) Card(style, shape = shape, colors = colors, content = { body() })
    else Card(onClick, style, shape = shape, colors = colors, content = { body() })
}

@Composable
internal fun Metric(label: String, value: String, modifier: Modifier = Modifier, color: Color = Ink) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, color = Muted, style = MaterialTheme.typography.labelSmall)
        Text(value, color = color, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
internal fun Loading() {
    Box(Modifier.fillMaxWidth().padding(vertical = 16.dp), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(Modifier.size(82.dp), strokeWidth = 2.dp, trackColor = Border)
        Pip(Modifier.size(65.dp), searching = true)
    }
}

@Composable
internal fun StatusPanel(state: Load<*>, empty: String, retry: (() -> Unit)? = null) {
    if (state == Load.Loading) Loading() else Panel {
        Text((state as? Load.Error)?.message ?: empty, color = Muted)
        if (retry != null && state is Load.Error) TextButton(onClick = retry) { Text("Try again") }
    }
}
