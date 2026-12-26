package app.sitetrack.ui

import android.app.Activity
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import app.sitetrack.R

/** Indigo leads; green, orange and red carry status. One palette for light, one for dark. */
class SiteColors(
    val dark: Boolean,
    val paper: Color, val ink: Color, val kiln: Color, val green: Color, val ochre: Color,
    val rule: Color, val muted: Color, val card: Color, val accent: Color, val accent2: Color, val soft: Color,
)

private val LightSite = SiteColors(
    dark = false,
    paper = Color(0xFFF5F6FB), ink = Color(0xFF13142B), kiln = Color(0xFFE5383B), green = Color(0xFF12A05A),
    ochre = Color(0xFFF2771A), rule = Color(0xFFE7E8F3), muted = Color(0xFF6F728F), card = Color(0xFFFFFFFF),
    accent = Color(0xFF4A4DF0), accent2 = Color(0xFF8A6BFF), soft = Color(0xFFEEEFFE),
)
private val DarkSite = SiteColors(
    dark = true,
    paper = Color(0xFF0E0F1A), ink = Color(0xFFF2F3FC), kiln = Color(0xFFFF6B70), green = Color(0xFF38C880),
    ochre = Color(0xFFFFA24C), rule = Color(0xFF2B2E45), muted = Color(0xFF9EA1C0), card = Color(0xFF191B2C),
    accent = Color(0xFF8A8DFF), accent2 = Color(0xFFAB90FF), soft = Color(0xFF282A52),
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
    val hero = style(32, FontWeight.Bold)
    val title = style(23, FontWeight.Bold)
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

/** `mode` is "system", "light" or "dark". Colours glide when it changes. */
@Composable
fun SiteTrackTheme(mode: String, content: @Composable () -> Unit) {
    val dark = mode == "dark" || (mode == "system" && isSystemInDarkTheme())
    val t = if (dark) DarkSite else LightSite

    @Composable
    fun glide(color: Color): Color = animateColorAsState(color, tween(350), label = "theme").value
    val c = SiteColors(
        dark, glide(t.paper), glide(t.ink), glide(t.kiln), glide(t.green), glide(t.ochre), glide(t.rule),
        glide(t.muted), glide(t.card), glide(t.accent), glide(t.accent2), glide(t.soft),
    )

    val view = LocalView.current
    SideEffect {
        val window = (view.context as? Activity)?.window ?: return@SideEffect
        val bars = WindowCompat.getInsetsController(window, view)
        bars.isAppearanceLightStatusBars = !dark
        bars.isAppearanceLightNavigationBars = !dark
    }

    val scheme = if (dark) {
        darkColorScheme(primary = c.accent, onPrimary = Color.White, background = c.paper, onBackground = c.ink, surface = c.card, onSurface = c.ink, surfaceVariant = c.card, onSurfaceVariant = c.muted, outline = c.rule, outlineVariant = c.rule, error = c.kiln)
    } else {
        lightColorScheme(primary = c.accent, onPrimary = Color.White, background = c.paper, onBackground = c.ink, surface = c.card, onSurface = c.ink, surfaceVariant = c.card, onSurfaceVariant = c.muted, outline = c.rule, outlineVariant = c.rule, error = c.kiln)
    }
    CompositionLocalProvider(LocalSiteColors provides c) {
        MaterialTheme(colorScheme = scheme, typography = MaterialTypography, content = content)
    }
}
