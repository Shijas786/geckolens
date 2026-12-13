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
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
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

@Composable
internal fun Pip(
    modifier: Modifier = Modifier, searching: Boolean = false, rank: HunterRank = LocalHunterRank.current,
) {
    val motion = rememberInfiniteTransition(label = "Pip")
    val bob = motion.animateFloat(-1f, 1f, infiniteRepeatable(
        tween(if (searching) 480 else 1480, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "Hover")
    val blink = motion.animateFloat(0f, 1f,
        infiniteRepeatable(tween(4550, easing = LinearEasing)), label = "Blink")
    val (openArt, blinkArt) = when (rank) {
        HunterRank.SCOUT -> R.drawable.pip to R.drawable.pip_blink
        HunterRank.TRACKER -> R.drawable.tide to R.drawable.tide_blink
        HunterRank.RUG_HUNTER -> R.drawable.dawn to R.drawable.dawn_blink
        HunterRank.APEX_SEEKER -> R.drawable.nova to R.drawable.nova_blink
    }
    val open = painterResource(openArt)
    val closed = painterResource(blinkArt)
    val eyesClosed by remember { derivedStateOf { blink.value in 0.63f..0.669f || blink.value in 0.711f..0.74f } }
    Box(modifier.aspectRatio(1f)) {
        Canvas(Modifier.fillMaxSize()) {
            val spread = size.width * (.34f + bob.value * .025f)
            drawOval(Brush.radialGradient(listOf(Color.Black.copy(alpha = .55f), Color.Transparent),
                Offset(center.x, size.height * .94f), spread),
                Offset(center.x - spread, size.height * .905f), Size(spread * 2, size.height * .07f))
        }
        Image(if (eyesClosed) closed else open, null, Modifier.fillMaxSize().graphicsLayer {
            translationY = size.height * bob.value * if (searching) .07f else .019f
            rotationZ = bob.value * if (searching) 7f else 1.6f
            scaleY = 1f - bob.value * .012f
        })
        Canvas(Modifier.fillMaxSize()) {
            val star = Offset(size.width * .596f, size.height * .175f)
            val glint = (1f - abs(blink.value - .31f) * 11).coerceIn(0f, 1f)
            if (glint > 0f) rotate(glint * 65, star) {
                scale(glint, glint, star) {
                    val r = size.width * .082f
                    drawOval(Color.White, star - Offset(r, r * .13f), Size(2*r, .26f*r))
                    drawOval(Color.White, star - Offset(r * .13f, r), Size(.26f*r, 2*r))
                }
            }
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
