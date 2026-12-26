package app.sitetrack.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

val CardShape = RoundedCornerShape(20.dp)
private val ButtonShape = RoundedCornerShape(16.dp)
private val Pill = RoundedCornerShape(50)

@Composable
fun brandBrush(): Brush = Brush.linearGradient(
    if (Site.colors.dark) listOf(Color(0xFF4446D8), Color(0xFF7454D6)) else listOf(Color(0xFF4A4DF0), Color(0xFF8A6BFF)),
)

/** A card: soft shadow in light mode, a thin edge in dark mode. */
@Composable
fun Modifier.cardSurface(): Modifier {
    val c = Site.colors
    val base = if (c.dark) this else this.shadow(10.dp, CardShape, clip = false, ambientColor = Color(0x142A2F7A), spotColor = Color(0x222A2F7A))
    return base.clip(CardShape).background(c.card).border(1.dp, if (c.dark) c.rule else Color.White.copy(alpha = 0.6f), CardShape)
}

@Composable
fun Card(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val base = if (onClick != null) modifier.fillMaxWidth().pressable(onClick = onClick) else modifier.fillMaxWidth()
    Column(base.cardSurface().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
}

@Composable
fun Rule(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(1.dp).background(Site.colors.rule))
}

enum class Tone { Green, Ochre, Kiln, Muted, Ink, Accent }

@Composable
fun toneColor(tone: Tone): Color = when (tone) {
    Tone.Green -> Site.colors.green
    Tone.Ochre -> Site.colors.ochre
    Tone.Kiln -> Site.colors.kiln
    Tone.Muted -> Site.colors.muted
    Tone.Ink -> Site.colors.ink
    Tone.Accent -> Site.colors.accent
}

/** Status shown as a small pill. */
@Composable
fun Stamp(text: String, tone: Tone, modifier: Modifier = Modifier, filled: Boolean = false) {
    val c = toneColor(tone)
    Box(modifier.clip(Pill).background(if (filled) c else c.copy(alpha = 0.12f)).padding(horizontal = 12.dp, vertical = 5.dp)) {
        Text(text, style = AppText.stamp, color = if (filled) Color.White else c)
    }
}

/** A coloured dot with a word, as in the worker list. */
@Composable
fun StatusDot(text: String, tone: Tone) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(toneColor(tone)))
        Spacer(Modifier.width(6.dp))
        Text(text, style = AppText.label, color = toneColor(tone))
    }
}

/** An icon on a pale circle of its own colour. */
@Composable
fun IconBubble(icon: ImageVector, color: Color, size: Int = 44) {
    Box(Modifier.size(size.dp).clip(CircleShape).background(color.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size((size / 2).dp))
    }
}

@Composable
fun IconBtn(icon: ImageVector, label: String, onClick: () -> Unit, badge: Int = 0, filled: Boolean = false) {
    val c = Site.colors
    Box(Modifier.size(46.dp)) {
        Box(
            Modifier.size(42.dp).align(Alignment.Center).clip(RoundedCornerShape(14.dp)).background(if (filled) c.accent else Color.Transparent).clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = label, tint = if (filled) Color.White else c.ink, modifier = Modifier.size(23.dp))
        }
        if (badge > 0) {
            Box(Modifier.align(Alignment.TopEnd).size(18.dp).clip(CircleShape).background(c.kiln), contentAlignment = Alignment.Center) {
                Text(if (badge > 9) "9+" else badge.toString(), style = AppText.nav, color = Color.White)
            }
        }
    }
}

@Composable
fun StatCard(icon: ImageVector, color: Color, label: String, value: String, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    val base = if (onClick != null) modifier.pressable(onClick = onClick) else modifier
    Column(base.cardSurface().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        IconBubble(icon, color, 38)
        Text(label, style = AppText.small, color = Site.colors.muted, maxLines = 1)
        Text(value, style = AppText.figure, color = Site.colors.ink, maxLines = 1)
    }
}

@Composable
fun InfoRow(label: String, value: String, color: Color = Site.colors.ink, strong: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = if (strong) AppText.heading else AppText.body, color = if (strong) Site.colors.ink else Site.colors.muted, modifier = Modifier.weight(1f))
        Text(value, style = if (strong) AppText.figure else AppText.bodyStrong, color = color)
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(text, style = AppText.heading, color = Site.colors.ink, modifier = modifier)
}

@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, busy: Boolean = false, icon: ImageVector? = null) {
    val c = Site.colors
    val glow = if (enabled) modifier.shadow(10.dp, ButtonShape, clip = false, ambientColor = c.accent, spotColor = c.accent) else modifier
    Row(
        glow
            .heightIn(min = 54.dp)
            .pressable(enabled = enabled && !busy, onClick = onClick)
            .clip(ButtonShape)
            .background(if (enabled) brandBrush() else Brush.linearGradient(listOf(c.rule, c.rule)))
            .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = if (enabled) 0.18f else 0f), Color.Transparent)))
            .padding(horizontal = 22.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (busy) {
            Spinner(Color.White)
        } else {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = if (enabled) Color.White else c.muted)
                Spacer(Modifier.width(10.dp))
            }
            Text(text, style = AppText.button, color = if (enabled) Color.White else c.muted)
        }
    }
}

/** The quieter button: a pale indigo fill. */
@Composable
fun GhostButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, icon: ImageVector? = null) {
    val c = Site.colors
    Row(
        modifier.heightIn(min = 50.dp).pressable(enabled = enabled, onClick = onClick).clip(ButtonShape).background(c.soft).padding(horizontal = 18.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = c.accent, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = AppText.button, color = if (enabled) c.accent else c.muted)
    }
}

@Composable
fun TextAction(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, tone: Tone = Tone.Accent) {
    Box(modifier.heightIn(min = 40.dp).pressable(onClick = onClick).clip(Pill).padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
        Text(text, style = AppText.bodyStrong, color = if (tone == Tone.Ink) Site.colors.accent else toneColor(tone))
    }
}

/** A selection chip. */
@Composable
fun Choice(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = Site.colors
    val fill by animateColorAsState(if (selected) c.accent else c.card, label = "chip")
    val ink by animateColorAsState(if (selected) Color.White else c.ink, label = "chipText")
    Box(
        modifier.heightIn(min = 42.dp).pressable(onClick = onClick).clip(Pill).background(fill)
            .border(1.dp, if (selected) Color.Transparent else c.rule, Pill).padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = AppText.bodyStrong, color = ink, maxLines = 1)
    }
}

/** A row of chips that scrolls sideways. */
@Composable
fun Chips(content: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), content = content)
}

@Composable
fun Field(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    keyboardType: KeyboardType = KeyboardType.Text,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.Words,
    singleLine: Boolean = true,
    supporting: String? = null,
    placeholder: String? = null,
) {
    val c = Site.colors
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = AppText.small, color = c.muted)
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            placeholder = if (placeholder != null) { { Text(placeholder, style = AppText.body, color = c.muted) } } else null,
            singleLine = singleLine,
            minLines = if (singleLine) 1 else 3,
            shape = RoundedCornerShape(14.dp),
            textStyle = AppText.body,
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType, capitalization = capitalization),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = c.accent, unfocusedBorderColor = c.rule, cursorColor = c.accent,
                focusedTextColor = c.ink, unfocusedTextColor = c.ink, focusedContainerColor = c.card, unfocusedContainerColor = c.card,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
        if (supporting != null) Text(supporting, style = AppText.small, color = c.muted)
    }
}

/** The white bar at the top of a screen. With `onBack` the title is centred, otherwise it sits large on the left. */
@Composable
fun ScreenHeader(
    title: String,
    modifier: Modifier = Modifier,
    backText: String? = null,
    onBack: (() -> Unit)? = null,
    subtitle: String? = null,
    below: (@Composable () -> Unit)? = null,
    action: @Composable () -> Unit = {},
) {
    val c = Site.colors
    Column(modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp)) {
        if (onBack != null) {
            Box(Modifier.fillMaxWidth().heightIn(min = 46.dp)) {
                Box(Modifier.align(Alignment.CenterStart)) { IconBtn(Icn.ArrowLeft, backText ?: "Back", onBack) }
                Text(title, style = AppText.heading, color = c.ink, textAlign = TextAlign.Center, maxLines = 1, modifier = Modifier.align(Alignment.Center).padding(horizontal = 80.dp))
                Box(Modifier.align(Alignment.CenterEnd)) { action() }
            }
        } else {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    if (subtitle != null) Text(subtitle, style = AppText.body, color = c.muted)
                    Text(title, style = AppText.title, color = c.ink)
                }
                action()
            }
        }
        below?.invoke()
    }
}

@Composable
fun Hint(text: String, modifier: Modifier = Modifier) {
    Text(text, style = AppText.body, color = Site.colors.muted, textAlign = TextAlign.Center, modifier = modifier.fillMaxWidth().padding(24.dp))
}

@Composable
fun Banner(text: String, tone: Tone, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    val c = toneColor(tone)
    Row(
        modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clip(RoundedCornerShape(16.dp)).background(Site.colors.card)
            .border(1.dp, c.copy(alpha = 0.4f), RoundedCornerShape(16.dp)).let { if (onClick != null) it.clickable(onClick = onClick) else it }.padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(c))
        Spacer(Modifier.width(12.dp))
        Text(text, style = AppText.body, color = Site.colors.ink)
    }
}

private val AvatarColors = listOf(Color(0xFF4A4DF0), Color(0xFF14A35A), Color(0xFFF57C1F), Color(0xFF9B4DE0), Color(0xFF0E8FB8), Color(0xFFD6447A))

fun initialsOf(name: String): String = name.trim().split(" ").filter { it.isNotEmpty() }.take(2).joinToString("") { it.take(1) }.uppercase()

/** The first letters of a name on a circle; each person keeps the same colour. */
@Composable
fun Avatar(name: String, size: Int = 44) {
    val color = AvatarColors[(name.hashCode() and 0x7fffffff) % AvatarColors.size]
    Box(Modifier.size(size.dp).clip(CircleShape).background(color.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
        Text(initialsOf(name), style = if (size > 56) AppText.title else AppText.bodyStrong, color = color)
    }
}

/** A square coloured tile with a word under it, for the feature grid. */
@Composable
fun Tile(icon: ImageVector, color: Color, label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(modifier.pressable(onClick = onClick).clip(RoundedCornerShape(16.dp)).padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(54.dp).clip(RoundedCornerShape(18.dp)).background(Brush.verticalGradient(listOf(color.copy(alpha = 0.20f), color.copy(alpha = 0.09f)))), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(25.dp))
        }
        Text(label, style = AppText.nav, color = Site.colors.ink, textAlign = TextAlign.Center, maxLines = 2)
    }
}

@Composable
fun RowSpacer(width: Int = 12) = Spacer(Modifier.width(width.dp))

@Composable
fun ChoiceRow(content: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}
