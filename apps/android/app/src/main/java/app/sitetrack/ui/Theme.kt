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
 * The palette has jobs: kiln-red is the single main action on a screen, green only means present or paid,
 * ochre only means waiting or needs attention. Everything else is ink on paper with grey ruled lines.
 */
class SiteColors(
    val paper: Color,
    val ink: Color,
    val kiln: Color,
    val green: Color,
    val ochre: Color,
    val rule: Color,
    val muted: Color,
)

private val LightSite = SiteColors(
    paper = Color(0xFFF5F0E6), ink = Color(0xFF1C1B19), kiln = Color(0xFFB4421F), green = Color(0xFF2E6B3F),
    ochre = Color(0xFF9A7314), rule = Color(0xFFCFC7B6), muted = Color(0xFF6B665B),
)
private val DarkSite = SiteColors(
    paper = Color(0xFF1A1917), ink = Color(0xFFEDE7DA), kiln = Color(0xFFE0714A), green = Color(0xFF5BAE72),
    ochre = Color(0xFFD9AE4A), rule = Color(0xFF3A3731), muted = Color(0xFFA29B8C),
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
    val label = TextStyle(fontFamily = Mukta, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 1.2.sp)
    val stamp = TextStyle(fontFamily = Mukta, fontWeight = FontWeight.Bold, fontSize = 13.sp, lineHeight = 16.sp, letterSpacing = 0.8.sp)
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
            primary = c.kiln, onPrimary = c.paper, background = c.paper, onBackground = c.ink, surface = c.paper, onSurface = c.ink,
            surfaceVariant = c.paper, onSurfaceVariant = c.muted, outline = c.rule, outlineVariant = c.rule, error = c.kiln,
        )
    } else {
        lightColorScheme(
            primary = c.kiln, onPrimary = c.paper, background = c.paper, onBackground = c.ink, surface = c.paper, onSurface = c.ink,
            surfaceVariant = c.paper, onSurfaceVariant = c.muted, outline = c.rule, outlineVariant = c.rule, error = c.kiln,
        )
    }
    CompositionLocalProvider(LocalSiteColors provides c) {
        MaterialTheme(colorScheme = scheme, typography = MaterialTypography, content = content)
    }
}
