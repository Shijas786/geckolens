package com.geckolens.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.os.Build
import android.widget.ImageView
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.geckolens.HunterRank
import com.geckolens.R
import com.geckolens.ui.theme.*
import kotlin.math.*

@Composable
internal fun Display(text: String, size: Int, modifier: Modifier = Modifier, color: Color = Ink) {
    Text(text.uppercase(), modifier, color = color,
        style = TextStyle(fontSize = size.sp, lineHeight = (size * 1.1).sp, fontFamily = Dash,
            shadow = Shadow(Color(0x99381B60), Offset(0f, size * .19f), 1f)))
}

@Composable
internal fun Valley(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val drift = rememberInfiniteTransition(label = "Dusk").animateFloat(0f, 1f,
        infiniteRepeatable(tween(6000, easing = LinearEasing)), label = "Fireflies")
    Box(modifier.fillMaxWidth().clipToBounds()) {
        Image(painterResource(R.drawable.valley), null, Modifier.matchParentSize(), contentScale = ContentScale.FillBounds)
        content()
        Canvas(Modifier.matchParentSize()) {
            repeat(16) { i ->
                val t = (drift.value + i * .38197f) % 1f
                val alpha = sin(t * PI).toFloat()
                val x = (.50f + (i * .1723f) % .49f) * size.width + 6.dp.toPx() * sin(t * 6.28f)
                val y = (.94f - t * .34f - (i % 4) * .114f) * size.height
                val point = Offset(x, y)
                val radius = (1.2f + i % 3 * .45f).dp.toPx()
                drawCircle(CautionAmber.copy(alpha = .12f * alpha), radius * 2, point)
                drawCircle(Color(0xFFFFF3AC).copy(alpha = .9f * alpha), radius, point)
            }
        }
    }
}

internal val LocalHunterRank = staticCompositionLocalOf { HunterRank.SCOUT }

internal enum class Pose(val duration: Long = 0) {
    IDLE, SCAN, WAVE(1500), ALERT(1400), WINK(1500), BUBBLE(2100), DANCE(1800)
}

private val clips = mapOf(
    HunterRank.SCOUT to intArrayOf(R.raw.pip_idle, R.raw.pip_scan, R.raw.pip_wave, R.raw.pip_alert,
        R.raw.pip_wink, R.raw.pip_bubble, R.raw.pip_dance),
    HunterRank.TRACKER to intArrayOf(R.raw.tide_idle, R.raw.tide_scan, R.raw.tide_wave, R.raw.tide_alert,
        R.raw.tide_wink, R.raw.tide_bubble, R.raw.tide_dance),
    HunterRank.RUG_HUNTER to intArrayOf(R.raw.dawn_idle, R.raw.dawn_scan, R.raw.dawn_wave, R.raw.dawn_alert,
        R.raw.dawn_wink, R.raw.dawn_bubble, R.raw.dawn_dance),
    HunterRank.APEX_SEEKER to intArrayOf(R.raw.nova_idle, R.raw.nova_scan, R.raw.nova_wave, R.raw.nova_alert,
        R.raw.nova_wink, R.raw.nova_bubble, R.raw.nova_dance),
)

@Composable
internal fun Pip(
    modifier: Modifier = Modifier, searching: Boolean = false, rank: HunterRank = LocalHunterRank.current,
    reaction: Pose? = null, trigger: Any? = null, miniature: Boolean = false,
) {
    val (openArt, blinkArt) = when (rank) {
        HunterRank.SCOUT -> R.drawable.pip to R.drawable.pip_blink
        HunterRank.TRACKER -> R.drawable.tide to R.drawable.tide_blink
        HunterRank.RUG_HUNTER -> R.drawable.dawn to R.drawable.dawn_blink
        HunterRank.APEX_SEEKER -> R.drawable.nova to R.drawable.nova_blink
    }
    var playing by remember(trigger, reaction) { mutableStateOf(reaction) }
    LaunchedEffect(trigger, reaction) {
        if (reaction != null) {
            delay(reaction.duration)
            playing = null
        }
    }
    val pose = playing ?: if (searching) Pose.SCAN else Pose.IDLE
    Box(modifier.aspectRatio(1f)) {
        Canvas(Modifier.fillMaxSize()) {
            val spread = size.width * .34f
            drawOval(Brush.radialGradient(listOf(Color.Black.copy(alpha = .55f), Color.Transparent),
                Offset(center.x, size.height * .94f), spread),
                Offset(center.x - spread, size.height * .905f), Size(spread * 2, size.height * .07f))
        }
        if (Build.VERSION.SDK_INT >= 28 && !miniature && android.animation.ValueAnimator.areAnimatorsEnabled()) {
            val clip = clips.getValue(rank)[pose.ordinal]
            key(clip, trigger) {
                AndroidView(modifier = Modifier.fillMaxSize(), factory = { context ->
                    ImageView(context).apply {
                        val source = ImageDecoder.createSource(resources, clip)
                        val animation = ImageDecoder.decodeDrawable(source) as AnimatedImageDrawable
                        setImageDrawable(animation)
                        animation.start()
                    }
                }, onRelease = { (it.drawable as? AnimatedImageDrawable)?.stop() })
            }
        } else {
            val blink = rememberInfiniteTransition(label = "Pip").animateFloat(0f, 1f,
                infiniteRepeatable(tween(4550, easing = LinearEasing)), label = "Blink")
            val closed by remember { derivedStateOf { blink.value in .63f.. .669f || blink.value in .711f.. .74f } }
            Image(painterResource(if (closed) blinkArt else openArt), null, Modifier.fillMaxSize())
        }
    }
}

@Composable
internal fun RouteHeader(title: String, subtitle: String, art: Int) {
    Valley {
        Image(painterResource(art), null, Modifier.align(Alignment.CenterEnd)
            .padding(end = 10.dp).size(113.dp))
        Column(Modifier.padding(start = 20.dp, end = 127.dp, top = 23.dp, bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Display(title, 30)
            Text(subtitle, color = Ink, style = androidx.compose.material3.MaterialTheme.typography.bodyMedium)
        }
    }
}
