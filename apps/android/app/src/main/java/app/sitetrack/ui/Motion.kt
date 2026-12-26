package app.sitetrack.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.sitetrack.R
import kotlinx.coroutines.delay

/** Sinks a little while pressed, springs back when let go. */
@Composable
fun Modifier.pressable(enabled: Boolean = true, onClick: () -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.95f else 1f, spring(dampingRatio = 0.5f, stiffness = 600f), label = "press")
    return this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(interactionSource = source, indication = LocalIndication.current, enabled = enabled, onClick = onClick)
}

/** Fades and rises into place, a little later for each `index`. */
@Composable
fun Modifier.appear(index: Int = 0): Modifier {
    var shown by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(index.coerceAtMost(8) * 45L)
        shown = true
    }
    val p by animateFloatAsState(if (shown) 1f else 0f, tween(360, easing = FastOutSlowInEasing), label = "appear")
    return this.graphicsLayer {
        alpha = p
        translationY = (1f - p) * 48f
    }
}

/** The app's mark: white pin, hard hat and tick on an indigo tile. */
@Composable
fun LogoMark(size: Dp, modifier: Modifier = Modifier) {
    Box(
        modifier.size(size).clip(RoundedCornerShape(size * 0.28f)).background(Brush.linearGradient(listOf(Color(0xFF3D3FE8), Color(0xFF8A6BFF)))),
        contentAlignment = Alignment.Center,
    ) {
        Image(painterResource(R.drawable.ic_launcher_fg), contentDescription = "SiteTrack", modifier = Modifier.requiredSize(size * 1.5f))
    }
}

/** A bouncing mark with rings spreading from it, shown while something big loads. */
@Composable
fun LogoLoader(modifier: Modifier = Modifier) {
    val loop = rememberInfiniteTransition(label = "loader")
    val bounce by loop.animateFloat(0f, 1f, infiniteRepeatable(tween(650, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "bounce")
    val ring by loop.animateFloat(0f, 1f, infiniteRepeatable(tween(1600, easing = LinearEasing)), label = "ring")
    val accent = Site.colors.accent
    Column(modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(150.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                listOf(ring, (ring + 0.5f) % 1f).forEach { r ->
                    drawCircle(accent.copy(alpha = (1f - r) * 0.35f), radius = size.minDimension / 2f * (0.35f + 0.65f * r))
                }
            }
            LogoMark(68.dp, Modifier.graphicsLayer { translationY = -18f * bounce })
        }
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            repeat(3) { i ->
                val dot by loop.animateFloat(0.25f, 1f, infiniteRepeatable(tween(500, delayMillis = i * 140), RepeatMode.Reverse), label = "dot")
                Box(Modifier.size(8.dp).clip(CircleShape).background(accent.copy(alpha = dot)))
            }
        }
    }
}

/** A small turning arc, for buttons that are working. */
@Composable
fun Spinner(color: Color, size: Dp = 22.dp) {
    val loop = rememberInfiniteTransition(label = "spin")
    val angle by loop.animateFloat(0f, 360f, infiniteRepeatable(tween(800, easing = LinearEasing)), label = "angle")
    Canvas(Modifier.size(size)) {
        val w = 3.dp.toPx()
        drawArc(color, angle, 280f, false, Offset(w / 2, w / 2), Size(this.size.width - w, this.size.height - w), style = Stroke(w, cap = StrokeCap.Round))
    }
}

/** A grey block with light sweeping across it, standing in for content that is on its way. */
@Composable
fun Shimmer(modifier: Modifier) {
    val loop = rememberInfiniteTransition(label = "shimmer")
    val x by loop.animateFloat(-400f, 1200f, infiniteRepeatable(tween(1200, easing = LinearEasing)), label = "x")
    val base = Site.colors.rule
    val light = if (Site.colors.dark) Color(0xFF3A3E5C) else Color(0xFFF7F8FD)
    Box(modifier.background(Brush.linearGradient(listOf(base, light, base), start = Offset(x - 300f, 0f), end = Offset(x, 120f))))
}

@Composable
fun Skeletons(count: Int = 4) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        repeat(count) {
            Row(Modifier.fillMaxWidth().cardSurface().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Shimmer(Modifier.size(46.dp).clip(CircleShape))
                Spacer(Modifier.width(14.dp))
                Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    Shimmer(Modifier.width(170.dp).height(14.dp).clip(RoundedCornerShape(7.dp)))
                    Shimmer(Modifier.width(110.dp).height(11.dp).clip(RoundedCornerShape(6.dp)))
                }
            }
        }
    }
}

/** A number that counts up to its new value. */
@Composable
fun counted(value: Int): Int = animateIntAsState(value, tween(800, easing = FastOutSlowInEasing), label = "count").value

/** A tick that draws itself, then goes away: the answer to "did it save?". */
@Composable
fun SuccessBurst(text: String, onDone: () -> Unit) {
    val grow = remember { Animatable(0f) }
    val tick = remember { Animatable(0f) }
    LaunchedEffect(text) {
        grow.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 380f))
        tick.animateTo(1f, tween(320))
        delay(750)
        onDone()
    }
    val green = Site.colors.green
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)).clickable(onClick = onDone), contentAlignment = Alignment.Center) {
        Column(
            Modifier.graphicsLayer {
                scaleX = grow.value
                scaleY = grow.value
            }.width(230.dp).cardSurface().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Canvas(Modifier.size(88.dp)) {
                drawCircle(green)
                val w = size.width
                val a = Offset(w * 0.28f, w * 0.52f)
                val b = Offset(w * 0.44f, w * 0.68f)
                val c = Offset(w * 0.74f, w * 0.36f)
                val first = (tick.value * 2f).coerceAtMost(1f)
                val second = (tick.value * 2f - 1f).coerceIn(0f, 1f)
                drawLine(Color.White, a, a + (b - a) * first, strokeWidth = w * 0.09f, cap = StrokeCap.Round)
                if (second > 0f) drawLine(Color.White, b, b + (c - b) * second, strokeWidth = w * 0.09f, cap = StrokeCap.Round)
            }
            Text(text, style = AppText.heading, color = Site.colors.ink)
        }
    }
}
