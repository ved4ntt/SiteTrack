package app.sitetrack.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

private val Pill = RoundedCornerShape(50)
val CardShape = RoundedCornerShape(20.dp)

/** True inside the dark header, so actions there draw light. */
val LocalOnDark = compositionLocalOf { false }

/** A white rounded card. */
@Composable
fun Modifier.cardSurface(): Modifier = this.clip(CardShape).background(Site.colors.card)

@Composable
fun Rule(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(1.dp).background(Site.colors.rule))
}

enum class Tone { Green, Ochre, Kiln, Muted, Ink }

@Composable
fun toneColor(tone: Tone): Color = when (tone) {
    Tone.Green -> Site.colors.green
    Tone.Ochre -> Site.colors.ochre
    Tone.Kiln -> Site.colors.kiln
    Tone.Muted -> Site.colors.muted
    Tone.Ink -> Site.colors.ink
}

/** Status shown as a small pill. */
@Composable
fun Stamp(text: String, tone: Tone, modifier: Modifier = Modifier, filled: Boolean = false) {
    val c = toneColor(tone)
    Box(
        modifier.clip(Pill).background(if (filled) c else c.copy(alpha = 0.12f)).padding(horizontal = 12.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = AppText.stamp, color = if (filled) Color.White else c)
    }
}

/** The first letters of a name in a tinted circle. */
@Composable
fun Avatar(name: String) {
    val initials = name.trim().split(" ").filter { it.isNotEmpty() }.take(2).joinToString("") { it.take(1) }.uppercase()
    Box(Modifier.size(44.dp).clip(CircleShape).background(Site.colors.accent.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
        Text(initials, style = AppText.bodyStrong, color = Site.colors.accent)
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(text, style = AppText.bodyStrong, color = Site.colors.ink, modifier = modifier)
}

@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, busy: Boolean = false) {
    val c = Site.colors
    Box(
        modifier
            .heightIn(min = 56.dp)
            .clip(Pill)
            .background(if (enabled) c.ink else c.rule)
            .clickable(enabled = enabled && !busy, onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(if (busy) "…" else text, style = AppText.button, color = if (enabled) c.card else c.muted)
    }
}

@Composable
fun GhostButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val c = Site.colors
    Box(
        modifier
            .heightIn(min = 52.dp)
            .clip(Pill)
            .background(c.card)
            .border(1.dp, c.rule, Pill)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = AppText.button, color = if (enabled) c.ink else c.muted)
    }
}

/** A secondary text action. In the dark header it becomes a pill; the main one there is solid white. */
@Composable
fun TextAction(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, tone: Tone = Tone.Ink) {
    val onDark = LocalOnDark.current
    val main = onDark && tone == Tone.Kiln
    Box(
        modifier
            .heightIn(min = 44.dp)
            .clip(Pill)
            .background(if (main) Color.White else if (onDark) Color.White.copy(alpha = 0.12f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = if (onDark) 16.dp else 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        val color = when {
            main -> Color(0xFF12131A)
            onDark -> Color.White
            tone == Tone.Ink -> Site.colors.accent
            else -> toneColor(tone)
        }
        Text(text, style = AppText.bodyStrong, color = color)
    }
}

/** A pill selection chip, used for site filters, roles and radius choices. */
@Composable
fun Choice(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = Site.colors
    Box(
        modifier
            .heightIn(min = 44.dp)
            .clip(Pill)
            .background(if (selected) c.ink else c.card)
            .border(1.dp, if (selected) c.ink else c.rule, Pill)
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = AppText.body, color = if (selected) c.card else c.ink)
    }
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
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, style = AppText.small) },
        placeholder = if (placeholder != null) { { Text(placeholder, style = AppText.body, color = c.muted) } } else null,
        supportingText = if (supporting != null) { { Text(supporting, style = AppText.small) } } else null,
        singleLine = singleLine,
        minLines = if (singleLine) 1 else 4,
        shape = RoundedCornerShape(16.dp),
        textStyle = AppText.body,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType, capitalization = capitalization),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = c.accent,
            unfocusedBorderColor = c.rule,
            focusedLabelColor = c.accent,
            unfocusedLabelColor = c.muted,
            cursorColor = c.accent,
            focusedTextColor = c.ink,
            unfocusedTextColor = c.ink,
            focusedContainerColor = c.card,
            unfocusedContainerColor = c.card,
        ),
        modifier = modifier.fillMaxWidth(),
    )
}

/**
 * The dark top of a screen with the grey sheet rounding up into it. `below` adds content inside the dark area,
 * `action` sits at the top right.
 */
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
    Column(modifier.fillMaxWidth().background(c.night).statusBarsPadding()) {
        CompositionLocalProvider(LocalOnDark provides true) {
            if (onBack != null && backText != null) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextAction("‹ $backText", onBack)
                    Spacer(Modifier.weight(1f))
                    action()
                }
                Text(title, style = AppText.title, color = Color.White, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
            } else {
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        if (subtitle != null) Text(subtitle, style = AppText.body, color = Color.White.copy(alpha = 0.62f))
                        Text(title, style = AppText.title, color = Color.White)
                    }
                    action()
                }
            }
            below?.invoke()
        }
        Spacer(Modifier.height(12.dp))
        Box(Modifier.fillMaxWidth().height(22.dp).clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)).background(c.paper))
    }
}

/** A line of text that explains what to do next. Empty states use this. */
@Composable
fun Hint(text: String, modifier: Modifier = Modifier) {
    Text(text, style = AppText.body, color = Site.colors.muted, modifier = modifier.padding(horizontal = 20.dp, vertical = 24.dp))
}

@Composable
fun Banner(text: String, tone: Tone, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    val c = toneColor(tone)
    Row(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Site.colors.card)
            .border(1.dp, c.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
            .let { if (onClick != null) it.clickable(onClick = onClick) else it }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(c))
        Spacer(Modifier.width(12.dp))
        Text(text, style = AppText.body, color = Site.colors.ink)
    }
}

@Composable
fun RowSpacer(width: Int = 12) = Spacer(Modifier.width(width.dp))

@Composable
fun ChoiceRow(content: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}
