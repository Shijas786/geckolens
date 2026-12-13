package com.geckolens.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.geckolens.HunterProgress
import com.geckolens.ui.theme.*
import kotlinx.coroutines.delay

@Composable
internal fun RadarBanner(live: Boolean) {
    val pulse = rememberInfiniteTransition(label = "Radar beacon").animateFloat(
        .25f, .85f, infiniteRepeatable(tween(1100), RepeatMode.Reverse), label = "Beacon halo",
    )
    val shape = RoundedCornerShape(22.dp)
    Column(
        Modifier.fillMaxWidth()
            .background(Brush.linearGradient(listOf(Color(0xFF102C26), Elevated, Color(0xFF241833))), shape)
            .border(1.dp, Brush.horizontalGradient(listOf(SolanaMint.copy(alpha = .42f), SolanaViolet.copy(alpha = .55f))), shape)
            .padding(17.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Canvas(Modifier.size(13.dp)) {
                drawCircle(if (live) SolanaMint.copy(alpha = pulse.value * .45f) else Muted.copy(alpha = .28f))
                drawCircle(if (live) SolanaMint else Muted, radius = 3.dp.toPx())
            }
            Eyebrow(if (live) "01 / SOLANA RADAR · FEED READY" else "01 / SOLANA RADAR")
        }
        Text("Find the signal.", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black)
        Text("Discover Solana pools. Check risk before you act.", color = Muted, style = MaterialTheme.typography.bodySmall)
        Attribution()
    }
}

@Composable
internal fun HunterHud(progress: HunterProgress) {
    val shape = RoundedCornerShape(18.dp)
    val fill = animateFloatAsState(progress.fraction, spring(stiffness = Spring.StiffnessLow), label = "Rank progress")
    val shine = rememberInfiniteTransition(label = "XP shimmer").animateFloat(
        -.3f, 1.25f, infiniteRepeatable(tween(2100, easing = LinearEasing)), label = "XP highlight",
    )
    Column(
        Modifier.fillMaxWidth().background(Elevated, shape).border(1.dp, Border, shape).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column {
                Eyebrow("HUNTER RANK", GeckoLime)
                Text(progress.rank.label, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            }
            Badge("${progress.xp} XP", SolanaMint)
        }
        Canvas(Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(6.dp)).semantics {
            progressBarRangeInfo = ProgressBarRangeInfo(progress.fraction, 0f..1f)
        }) {
            drawRoundRect(Border, cornerRadius = CornerRadius(size.height / 2))
            val width = size.width * fill.value.coerceIn(0f, 1f)
            if (width > 0f) {
                val rounding = CornerRadius(size.height / 2)
                val bar = Size(width, size.height)
                drawRoundRect(Brush.horizontalGradient(listOf(SolanaViolet, SolanaMint), endX = width), size = bar, cornerRadius = rounding)
                val center = shine.value * width
                drawRoundRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = .68f), Color.Transparent),
                    startX = center - size.width * .13f, endX = center + size.width * .13f), size = bar, cornerRadius = rounding)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("${progress.scannedCount} audits", color = Muted, style = MaterialTheme.typography.labelSmall)
            Text(progress.nextRank?.let { "${it.threshold - progress.xp} XP to ${it.label}" } ?: "Top rank",
                color = Muted, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
internal fun RewardPill(progress: HunterProgress, modifier: Modifier = Modifier) {
    var amount by remember { mutableIntStateOf(0) }
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(progress.xp) {
        val reward = progress.reward ?: return@LaunchedEffect
        amount = reward.xp
        visible = true
        delay(2100)
        visible = false
    }
    AnimatedVisibility(visible, modifier, enter = slideInVertically { it } + fadeIn(),
        exit = slideOutVertically { it / 2 } + fadeOut()) {
        Badge("+$amount XP", SolanaMint)
    }
}

@Composable
internal fun SpringButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale = animateFloatAsState(if (pressed) .94f else 1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy), label = "Press scale")
    Button(onClick, modifier.graphicsLayer { scaleX = scale.value; scaleY = scale.value }, enabled,
        interactionSource = interaction, content = content)
}
