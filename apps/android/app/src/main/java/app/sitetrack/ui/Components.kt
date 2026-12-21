package app.sitetrack.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp

private val Corner = RoundedCornerShape(4.dp)

/** A hairline ruled line, like the lines of a ledger book. */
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

/** Status shown as a small outlined stamp, never as a coloured pill with an icon. */
@Composable
fun Stamp(text: String, tone: Tone, modifier: Modifier = Modifier, filled: Boolean = false) {
    val c = toneColor(tone)
    Box(
        modifier
            .clip(RoundedCornerShape(2.dp))
            .background(if (filled) c else Color.Transparent)
            .border(1.dp, c, RoundedCornerShape(2.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text.uppercase(), style = AppText.stamp, color = if (filled) Site.colors.paper else c)
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(text.uppercase(), style = AppText.label, color = Site.colors.muted, modifier = modifier)
}

@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, busy: Boolean = false) {
    val c = Site.colors
    Box(
        modifier
            .heightIn(min = 52.dp)
            .clip(Corner)
            .background(if (enabled) c.kiln else c.rule)
            .clickable(enabled = enabled && !busy, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(if (busy) "…" else text, style = AppText.button, color = c.paper)
    }
}

@Composable
fun GhostButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val c = Site.colors
    Box(
        modifier
            .heightIn(min = 48.dp)
            .clip(Corner)
            .border(BorderStroke(1.dp, if (enabled) c.ink else c.rule), Corner)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = AppText.button, color = if (enabled) c.ink else c.muted)
    }
}

/** A quiet underlined text action, for secondary things like Back or Add many. */
@Composable
fun TextAction(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, tone: Tone = Tone.Ink) {
    Box(modifier.heightIn(min = 48.dp).clickable(onClick = onClick).padding(horizontal = 4.dp), contentAlignment = Alignment.Center) {
        Text(text, style = AppText.bodyStrong, color = toneColor(tone), textDecoration = TextDecoration.Underline)
    }
}

/** A square selection chip, used for site filters, roles and radius choices. */
@Composable
fun Choice(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = Site.colors
    Box(
        modifier
            .heightIn(min = 44.dp)
            .clip(Corner)
            .background(if (selected) c.ink else Color.Transparent)
            .border(1.dp, if (selected) c.ink else c.rule, Corner)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = AppText.body, color = if (selected) c.paper else c.ink)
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
        shape = Corner,
        textStyle = AppText.body,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType, capitalization = capitalization),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = c.ink,
            unfocusedBorderColor = c.rule,
            focusedLabelColor = c.ink,
            unfocusedLabelColor = c.muted,
            cursorColor = c.kiln,
            focusedTextColor = c.ink,
            unfocusedTextColor = c.ink,
            focusedContainerColor = Color.Transparent,
            unfocusedContainerColor = Color.Transparent,
        ),
        modifier = modifier.fillMaxWidth(),
    )
}

/** Screen title row with an optional Back action on the left and one action on the right. */
@Composable
fun ScreenHeader(title: String, modifier: Modifier = Modifier, backText: String? = null, onBack: (() -> Unit)? = null, action: @Composable () -> Unit = {}) {
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp).heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null && backText != null) {
                TextAction("‹ $backText", onBack)
                Spacer(Modifier.weight(1f))
            } else {
                Text(title, style = AppText.title, color = Site.colors.ink, modifier = Modifier.weight(1f))
            }
            action()
        }
        if (onBack != null) {
            Text(title, style = AppText.title, color = Site.colors.ink, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
        }
    }
}

/** A line of text that explains what to do next. Empty states use this, with no illustrations. */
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
            .background(c.copy(alpha = 0.12f))
            .let { if (onClick != null) it.clickable(onClick = onClick) else it }
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(3.dp).height(20.dp).background(c))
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
