package app.sitetrack.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.sitetrack.R

/** White and light, as in the owner's mockups. Indigo leads; green, orange and red carry status. */
class SiteColors(
    val paper: Color, val ink: Color, val kiln: Color, val green: Color, val ochre: Color,
    val rule: Color, val muted: Color, val card: Color, val accent: Color, val accent2: Color, val soft: Color,
)

private val LightSite = SiteColors(
    paper = Color(0xFFF7F8FC), ink = Color(0xFF13142B), kiln = Color(0xFFE5383B), green = Color(0xFF14A35A),
    ochre = Color(0xFFF57C1F), rule = Color(0xFFE8E9F3), muted = Color(0xFF6F728F), card = Color(0xFFFFFFFF),
    accent = Color(0xFF4A4DF0), accent2 = Color(0xFF777CF8), soft = Color(0xFFEEEFFE),
)

val LocalSiteColors = staticCompositionLocalOf { LightSite }

object Site {
    val colors: SiteColors
        @Composable get() = LocalSiteColors.current
}

// Figtree (OFL). Hindi falls back to the phone's own Devanagari font.
val AppFont = FontFamily(
    Font(R.font.figtree_regular, FontWeight.Normal),
    Font(R.font.figtree_medium, FontWeight.Medium),
    Font(R.font.figtree_semibold, FontWeight.SemiBold),
    Font(R.font.figtree_bold, FontWeight.Bold),
)

private fun style(size: Int, weight: FontWeight) = TextStyle(fontFamily = AppFont, fontWeight = weight, fontSize = size.sp, lineHeight = (size * 1.4f).sp)

object AppText {
    val hero = style(30, FontWeight.Bold)
    val title = style(22, FontWeight.Bold)
    val figure = style(21, FontWeight.Bold)
    val heading = style(17, FontWeight.SemiBold)
    val button = style(16, FontWeight.SemiBold)
    val bodyStrong = style(15, FontWeight.SemiBold)
    val body = style(15, FontWeight.Normal)
    val small = style(13, FontWeight.Normal)
    val label = style(12, FontWeight.SemiBold)
    val stamp = style(12, FontWeight.SemiBold)
    val nav = style(11, FontWeight.Medium)
}

private val MaterialTypography = Typography(
    bodyLarge = AppText.body, bodyMedium = AppText.body, bodySmall = AppText.small,
    labelLarge = AppText.button, labelMedium = AppText.small, labelSmall = AppText.small,
    titleLarge = AppText.title, titleMedium = AppText.heading, titleSmall = AppText.bodyStrong,
    headlineSmall = AppText.heading, headlineMedium = AppText.title,
)

/** Always light, even when the phone is in dark mode: the design is drawn for white. */
@Composable
fun SiteTrackTheme(content: @Composable () -> Unit) {
    val c = LightSite
    val scheme = lightColorScheme(
        primary = c.accent, onPrimary = Color.White, background = c.paper, onBackground = c.ink, surface = c.card, onSurface = c.ink,
        surfaceVariant = c.card, onSurfaceVariant = c.muted, outline = c.rule, outlineVariant = c.rule, error = c.kiln,
    )
    CompositionLocalProvider(LocalSiteColors provides c) {
        MaterialTheme(colorScheme = scheme, typography = MaterialTypography, content = content)
    }
}
