package app.sitetrack.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.sitetrack.R

/**
 * Deep navy header, soft grey sheet, white rounded cards. Buttons are black pills. Indigo marks what is selected,
 * green means present, orange means needs attention, red means absent or an error.
 */
class SiteColors(
    val paper: Color,
    val ink: Color,
    val kiln: Color,
    val green: Color,
    val ochre: Color,
    val rule: Color,
    val muted: Color,
    val card: Color,
    val night: Color,
    val accent: Color,
)

private val LightSite = SiteColors(
    paper = Color(0xFFF2F3F7), ink = Color(0xFF12131A), kiln = Color(0xFFD93D32), green = Color(0xFF138A4B),
    ochre = Color(0xFFE8620E), rule = Color(0xFFE1E3EC), muted = Color(0xFF6B6F82), card = Color(0xFFFFFFFF),
    night = Color(0xFF171826), accent = Color(0xFF5257D6),
)
private val DarkSite = SiteColors(
    paper = Color(0xFF0F1016), ink = Color(0xFFF1F2F7), kiln = Color(0xFFFF6B5E), green = Color(0xFF3CC77A),
    ochre = Color(0xFFFF8A3D), rule = Color(0xFF2E3140), muted = Color(0xFF9A9EB2), card = Color(0xFF1B1D27),
    night = Color(0xFF171826), accent = Color(0xFF9296FF),
)

val LocalSiteColors = staticCompositionLocalOf { LightSite }

object Site {
    val colors: SiteColors
        @Composable get() = LocalSiteColors.current
}

val Mukta = FontFamily(
    Font(R.font.mukta_regular, FontWeight.Normal),
    Font(R.font.mukta_semibold, FontWeight.SemiBold),
    Font(R.font.mukta_bold, FontWeight.Bold),
)

/** Type scale. Body is 17 sp and up so it reads in bright sun; Mukta is drawn for Hindi and English together. */
object AppText {
    val title = TextStyle(fontFamily = Mukta, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 36.sp)
    val heading = TextStyle(fontFamily = Mukta, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 28.sp)
    val body = TextStyle(fontFamily = Mukta, fontWeight = FontWeight.Normal, fontSize = 17.sp, lineHeight = 25.sp)
    val bodyStrong = TextStyle(fontFamily = Mukta, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, lineHeight = 26.sp)
    val small = TextStyle(fontFamily = Mukta, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp)
    val label = TextStyle(fontFamily = Mukta, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.2.sp)
    val stamp = TextStyle(fontFamily = Mukta, fontWeight = FontWeight.Bold, fontSize = 13.sp, lineHeight = 16.sp, letterSpacing = 0.2.sp)
    val button = TextStyle(fontFamily = Mukta, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, lineHeight = 24.sp)
    val figure = TextStyle(fontFamily = Mukta, fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 28.sp)
}

private val MaterialTypography = Typography(
    bodyLarge = AppText.body, bodyMedium = AppText.body, bodySmall = AppText.small,
    labelLarge = AppText.button, labelMedium = AppText.small, labelSmall = AppText.small,
    titleLarge = AppText.title, titleMedium = AppText.heading, titleSmall = AppText.bodyStrong,
    headlineSmall = AppText.heading, headlineMedium = AppText.title,
)

@Composable
fun SiteTrackTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val c = if (dark) DarkSite else LightSite
    val scheme = if (dark) {
        darkColorScheme(
            primary = c.accent, onPrimary = Color.White, background = c.paper, onBackground = c.ink, surface = c.card, onSurface = c.ink,
            surfaceVariant = c.card, onSurfaceVariant = c.muted, outline = c.rule, outlineVariant = c.rule, error = c.kiln,
        )
    } else {
        lightColorScheme(
            primary = c.accent, onPrimary = Color.White, background = c.paper, onBackground = c.ink, surface = c.card, onSurface = c.ink,
            surfaceVariant = c.card, onSurfaceVariant = c.muted, outline = c.rule, outlineVariant = c.rule, error = c.kiln,
        )
    }
    CompositionLocalProvider(LocalSiteColors provides c) {
        MaterialTheme(colorScheme = scheme, typography = MaterialTypography, content = content)
    }
}
