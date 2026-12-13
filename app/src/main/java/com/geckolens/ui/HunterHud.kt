package com.geckolens.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalContext
import com.geckolens.util.FeedbackEngine
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.geckolens.HunterProgress
import com.geckolens.HunterRank
import com.geckolens.HunterReward
import com.geckolens.R
import com.geckolens.ui.theme.*
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HunterHud(progress: HunterProgress, wallet: String?, onWallet: () -> Unit, equip: (HunterRank?) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val context = LocalContext.current
    Valley {
        Pip(Modifier.align(Alignment.BottomEnd).padding(end = 10.dp, bottom = 20.dp)
            .widthIn(max = 470.dp).fillMaxWidth(.435f))
        Column {
            Row(Modifier.fillMaxWidth().padding(start = 17.dp, end = 15.dp, top = 5.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.scope), null, Modifier.size(30.dp))
                Spacer(Modifier.width(6.dp))
                Text("GeckoLens", style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Black, letterSpacing = (-1).sp)
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onWallet, colors = ButtonDefaults.textButtonColors(
                    containerColor = Ink.copy(alpha = .115f), contentColor = Ink)) {
                    Icon(Icons.Outlined.AccountBalanceWallet, null, Modifier.size(17.dp))
                    Spacer(Modifier.width(7.dp))
                    Text(wallet?.let { "${it.take(4)}…${it.takeLast(4)}" } ?: "Wallet")
                }
            }
            Box(Modifier.fillMaxWidth().clickable(onClickLabel = "Open Pip collection") {
                FeedbackEngine.react(context, FeedbackEngine.Reaction.CURIOUS)
                expanded = true
            }
                .padding(start = 21.dp, top = 22.dp, bottom = 34.dp)) {
                Column(Modifier.fillMaxWidth(.52f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Stars, null, Modifier.size(17.dp), tint = CautionAmber)
                        Text("  HUNTER  LV. 0${progress.rank.ordinal + 1}", color = CautionAmber, fontSize = 11.sp,
                            fontWeight = FontWeight.Black, letterSpacing = 1.sp)
                        Icon(Icons.Outlined.ChevronRight, null, Modifier.size(17.dp), tint = CautionAmber)
                    }
                    val size = when (progress.rank) {
                        HunterRank.SCOUT -> 41
                        HunterRank.TRACKER -> 31
                        else -> 23
                    }
                    Display(progress.rank.label, size)
                    Column(Modifier.fillMaxWidth(.92f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("${progress.xp} XP", style = MaterialTheme.typography.labelLarge, color = GeckoLime)
                            Spacer(Modifier.weight(1f))
                            Text("${progress.scannedCount} audits", color = Ink, style = MaterialTheme.typography.labelMedium)
                        }
                        ExperienceBar(progress)
                    }
                    Text(progress.nextRank?.let { "${it.threshold - progress.xp} XP to ${it.label}" } ?: "Top rank",
                        color = Ink, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
    if (expanded) ModalBottomSheet(onDismissRequest = { expanded = false },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Elevated) {
        val equipped = LocalHunterRank.current
        var preview by remember(progress.rank) { mutableStateOf(equipped) }
        var greetings by remember { mutableIntStateOf(0) }
        val emotes = remember { listOf(Pose.WAVE, Pose.WINK, Pose.BUBBLE, Pose.DANCE, Pose.ALERT) }
        fun play() {
            greetings = (greetings + 1) % emotes.size
            FeedbackEngine.react(context, when (emotes[greetings]) {
                Pose.BUBBLE -> FeedbackEngine.Reaction.CURIOUS
                Pose.ALERT -> FeedbackEngine.Reaction.WARNING
                else -> FeedbackEngine.Reaction.CHEER
            })
        }
        Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Display("Pip collection", 22)
                    Text("${progress.xp} XP  ·  ${progress.scannedCount} audits", color = Muted)
                    Spacer(Modifier.height(8.dp))
                    Text("Tap Pip for another emote. Pick a rank to try its colors.",
                        color = Ink, style = MaterialTheme.typography.bodySmall)
                }
                Crossfade(preview, animationSpec = tween(225), label = "Rank preview") { rank ->
                    Pip(Modifier.size(110.dp).clickable(onClickLabel = "Play with Pip") { play() },
                        rank = rank, reaction = emotes[greetings], trigger = greetings)
                }
            }
            HunterRank.entries.forEach { rank ->
                val current = rank == progress.rank
                val unlocked = progress.xp >= rank.threshold
                val color = if (current) GeckoLime else if (unlocked) Ink else Muted
                Row(Modifier.clip(RoundedCornerShape(16.dp))
                    .background(if (preview == rank) Raised else Color.Transparent)
                    .clickable {
                        preview = rank
                        FeedbackEngine.react(context, FeedbackEngine.Reaction.CURIOUS)
                    }.padding(9.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Pip(Modifier.size(41.dp), rank = rank, miniature = true)
                    Column(Modifier.weight(1f)) {
                        Text(rank.skinName(), color = color, style = MaterialTheme.typography.titleMedium)
                        Text(rank.label, color = Muted, style = MaterialTheme.typography.bodySmall)
                    }
                    if (!unlocked) Icon(Icons.Outlined.Lock, "Locked", Modifier.size(16.dp), tint = Muted)
                    else if (equipped == rank) Icon(Icons.Outlined.CheckCircle, "Equipped", Modifier.size(17.dp), tint = GeckoLime)
                    Text("${rank.threshold} XP", color = color)
                }
                if (current) ExperienceBar(progress)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                SpringButton(modifier = Modifier.weight(1f), enabled = preview <= progress.rank, onClick = {
                    equip(preview)
                    FeedbackEngine.react(context, FeedbackEngine.Reaction.CHEER)
                    expanded = false
                }) {
                    Text(if (preview <= progress.rank) "Equip ${preview.skinName()}" else "${preview.threshold - progress.xp} XP to unlock")
                }
                TextButton(onClick = { equip(null); expanded = false }) { Text("Auto rank") }
            }
            HorizontalDivider()
            Text("Earn XP", style = MaterialTheme.typography.titleLarge)
            HunterReward.entries.forEach {
                Row {
                    Text(it.action(), Modifier.weight(1f), color = Muted)
                    Text("+${it.xp} XP", color = CautionAmber, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

private fun HunterRank.skinName() = when (this) {
    HunterRank.SCOUT -> "Pip"
    HunterRank.TRACKER -> "Tide"
    HunterRank.RUG_HUNTER -> "Dawn"
    HunterRank.APEX_SEEKER -> "Nova"
}

private fun HunterReward.action() = when (this) {
    HunterReward.AUDIT -> "Audit a token"
    HunterReward.PRICE_ALERT -> "Set an alert"
    HunterReward.WALLET_SIGN -> "Sign a message"
}

@Composable
private fun ExperienceBar(progress: HunterProgress) {
    val fill = remember { Animatable(0f) }
    LaunchedEffect(progress.fraction) { fill.animateTo(progress.fraction, tween(720)) }
    Canvas(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(Color(0xB3120E28)).semantics {
        progressBarRangeInfo = ProgressBarRangeInfo(progress.fraction, 0f..1f)
    }) {
        val gap = 1.5.dp.toPx()
        val step = (size.width + gap) / 10
        repeat(10) { i ->
            val origin = Offset(i * step, 0f)
            val span = (step - gap).coerceAtLeast(0f)
            drawRect(Ink.copy(alpha = .24f), origin, Size(span, size.height))
            drawRect(GeckoLime, origin, Size(span * (fill.value * 10 - i).coerceIn(0f, 1f), size.height))
        }
    }
}

@Composable
internal fun RewardPill(progress: HunterProgress, modifier: Modifier = Modifier) {
    var previous by remember { mutableStateOf(progress.rank) }
    var visible by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var promoted by remember { mutableStateOf(false) }
    LaunchedEffect(progress.xp) {
        val reward = progress.reward ?: return@LaunchedEffect
        promoted = progress.rank > previous
        message = if (promoted) "${progress.rank.label} unlocked!  +${reward.xp} XP" else "+${reward.xp} XP"
        previous = progress.rank
        visible = true
        delay(1900)
        visible = false
    }
    AnimatedVisibility(visible, modifier, enter = slideInVertically { it } + scaleIn(initialScale = .65f) + fadeIn(),
        exit = slideOutVertically { it / 2 } + fadeOut()) {
        Box(contentAlignment = Alignment.Center) {
            val burst = remember { Animatable(0f) }
            LaunchedEffect(progress.xp) { burst.snapTo(0f); burst.animateTo(1f, tween(1050)) }
            Canvas(Modifier.matchParentSize()) {
                repeat(18) { i ->
                    val angle = i * 2.4f
                    val t = burst.value
                    val radius = t * (60 + i % 4 * 10).dp.toPx()
                    drawCircle(listOf(GeckoLime, CautionAmber, SolanaViolet)[i % 3].copy(alpha = 1f - t),
                        (2 + i % 3).dp.toPx(), center + Offset(cos(angle), sin(angle)) * radius)
                }
            }
            Row(Modifier.background(CautionAmber, CircleShape).padding(horizontal = 15.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically) {
                if (promoted) Pip(Modifier.size(50.dp), rank = progress.rank, reaction = Pose.DANCE)
                else Icon(Icons.Outlined.Stars, null, Modifier.size(20.dp), tint = Obsidian)
                Text("  $message", color = Obsidian, fontWeight = FontWeight.Black)
            }
        }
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
    Button(onClick, modifier.heightIn(min = 48.dp).graphicsLayer { scaleX = scale.value; scaleY = scale.value }, enabled,
        interactionSource = interaction, content = content)
}
