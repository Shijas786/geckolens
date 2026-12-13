package com.geckolens.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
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
internal fun Eyebrow(text: String, color: Color = SolanaMint) {
    Text(text, color = color, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold,
        fontSize = 11.sp, letterSpacing = 1.4.sp)
}

@Composable
internal fun PageHeading(label: String, title: String, subtitle: String) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Eyebrow(label)
        Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = Muted)
    }
}

@Composable
internal fun Badge(label: String, color: Color = SolanaMint) {
    val shape = RoundedCornerShape(10.dp)
    Text(label, color = color, style = MaterialTheme.typography.labelSmall,
        modifier = Modifier.background(color.copy(alpha = .09f), shape)
            .border(1.dp, color.copy(alpha = .25f), shape).padding(horizontal = 9.dp, vertical = 5.dp))
}

@Composable
internal fun Attribution() = Badge(ATTRIBUTION, GeckoLime)

@Composable
internal fun Panel(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    val colors = CardDefaults.cardColors(containerColor = Elevated)
    val style = modifier.fillMaxWidth().border(1.dp, Border, shape)
    val body: @Composable () -> Unit = {
        Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
    }
    if (onClick == null) Card(style, shape = shape, colors = colors, content = { body() })
    else Card(onClick, style, shape = shape, colors = colors, content = { body() })
}

@Composable
internal fun Metric(label: String, value: String, modifier: Modifier = Modifier, color: Color = Ink) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, color = Muted, style = MaterialTheme.typography.labelSmall)
        Text(value, color = color, fontFamily = FontFamily.Monospace, fontSize = 13.sp)
    }
}

@Composable
internal fun Loading() {
    Box(Modifier.fillMaxWidth().padding(vertical = 32.dp), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(Modifier.size(27.dp), strokeWidth = 2.dp)
    }
}

@Composable
internal fun StatusPanel(state: Load<*>, empty: String, retry: (() -> Unit)? = null) {
    if (state == Load.Loading) Loading() else Panel {
        Text((state as? Load.Error)?.message ?: empty, color = Muted)
        if (retry != null && state is Load.Error) TextButton(onClick = retry) { Text("Try again") }
    }
}
