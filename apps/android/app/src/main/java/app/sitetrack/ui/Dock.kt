package app.sitetrack.ui

import android.os.Build
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp

class DockItem(val icon: ImageVector, val label: String)

/** Space a scrolling screen leaves at the bottom so the dock never hides its last card. */
@Composable
fun DockSpace() = Spacer(Modifier.navigationBarsPadding().height(100.dp))

/** A page with the glass dock floating over it. What scrolls behind the dock shows through, blurred. */
@Composable
fun DockedPage(items: List<DockItem>, selected: Int, onSelect: (Int) -> Unit, content: @Composable () -> Unit) {
    val backdrop = rememberGraphicsLayer()
    var origin by remember { mutableStateOf(Offset.Zero) }
    val paper = Site.colors.paper
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier.fillMaxSize()
                .onGloballyPositioned { origin = it.positionInRoot() }
                .drawWithContent {
                    backdrop.record { this@drawWithContent.drawContent() }
                    drawLayer(backdrop)
                }
                .background(paper),
        ) { content() }
        GlassDock(items, selected, backdrop, origin, onSelect, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = 14.dp, vertical = 10.dp))
    }
}

/**
 * The dock: tap an item, or press and slide the glowing lens along and let go on the one you want.
 */
@Composable
private fun GlassDock(
    items: List<DockItem>,
    selected: Int,
    backdrop: GraphicsLayer,
    backdropOrigin: Offset,
    onSelect: (Int) -> Unit,
    modifier: Modifier,
) {
    val c = Site.colors
    val shape = RoundedCornerShape(34.dp)
    val glass = rememberGraphicsLayer()
    var origin by remember { mutableStateOf(Offset.Zero) }
    var width by remember { mutableIntStateOf(0) }
    var finger by remember { mutableStateOf<Float?>(null) }
    val haptics = LocalHapticFeedback.current
    val select by rememberUpdatedState(onSelect)
    val density = LocalDensity.current

    val pad = with(density) { 6.dp.toPx() }
    val cell = if (width > 0) (width - pad * 2) / items.size else 0f
    val held = finger != null
    val target = finger?.let { (it - pad - cell / 2f).coerceIn(0f, (cell * (items.size - 1)).coerceAtLeast(0f)) } ?: (selected * cell)
    val lens by animateFloatAsState(target, spring(dampingRatio = if (held) 0.8f else 0.62f, stiffness = if (held) Spring.StiffnessMedium else 380f), label = "lens")
    val swell by animateFloatAsState(if (held) 1.14f else 1f, spring(dampingRatio = 0.5f, stiffness = 500f), label = "swell")

    Box(
        modifier
            .fillMaxWidth()
            .height(68.dp)
            .shadow(18.dp, shape, clip = false, ambientColor = Color(0x40202470), spotColor = Color(0x55202470))
            .onGloballyPositioned { origin = it.positionInRoot() }
            .clip(shape)
            .drawBehind {
                // Real backdrop blur needs Android 12; older phones get the frosted tint alone.
                if (Build.VERSION.SDK_INT >= 31) {
                    glass.record { translate(backdropOrigin.x - origin.x, backdropOrigin.y - origin.y) { drawLayer(backdrop) } }
                    glass.renderEffect = BlurEffect(40f, 40f, TileMode.Clamp)
                    drawLayer(glass)
                }
            }
            .background(c.card.copy(alpha = if (Build.VERSION.SDK_INT >= 31) (if (c.dark) 0.62f else 0.66f) else 0.95f))
            .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = if (c.dark) 0.08f else 0.35f), Color.Transparent)))
            .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = if (c.dark) 0.28f else 0.95f), c.rule.copy(alpha = 0.5f))), shape)
            .onSizeChanged { width = it.width }
            .pointerInput(items.size) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    fun at(x: Float): Int = ((x / size.width) * items.size).toInt().coerceIn(0, items.size - 1)
                    var x = down.position.x
                    var over = at(x)
                    finger = x
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        change.consume()
                        if (!change.pressed) break
                        x = change.position.x
                        finger = x
                        if (at(x) != over) {
                            over = at(x)
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                    }
                    finger = null
                    select(at(x))
                }
            },
    ) {
        if (cell > 0f) {
            Box(
                Modifier
                    .graphicsLayer {
                        translationX = pad + lens
                        translationY = pad
                        scaleX = swell
                        scaleY = swell
                    }
                    .width(with(density) { cell.toDp() })
                    .height(56.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFF4A4DF0), Color(0xFF8A6BFF))))
                    .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.28f), Color.Transparent)))
                    .border(1.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(28.dp)),
            )
        }
        Row(Modifier.fillMaxSize().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            items.forEachIndexed { i, item ->
                // The colour follows how much of the lens is over this item.
                val cover = if (cell > 0f) (1f - kotlin.math.abs(lens - i * cell) / cell).coerceIn(0f, 1f) else 0f
                val tint = lerp(c.muted, Color.White, cover)
                Column(Modifier.weight(1f).graphicsLayer { translationY = -2f * cover }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(item.icon, contentDescription = item.label, tint = tint, modifier = Modifier.size(23.dp))
                    Text(item.label, style = AppText.nav, color = tint, maxLines = 1)
                }
            }
        }
    }
}
