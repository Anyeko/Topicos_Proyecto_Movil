package pe.gob.rsu.conductor.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import pe.gob.rsu.conductor.R

/** Paleta del panel web del sistema RSU. */
object RsuColors {
    val Navy = Color(0xFF002F5A)
    val Brand700 = Color(0xFF025A8A)
    val Brand = Color(0xFF0372AE)
    val Brand50 = Color(0xFFE8F2FA)
    val Brand200 = Color(0xFFBBD9EE)
    val Bg = Color(0xFFF3F6FB)
    val Ink = Color(0xFF0B2A4A)
    val Text = Color(0xFF334155)
    val Muted = Color(0xFF64748B)
    val Soft = Color(0xFF94A3B8)
    val Line = Color(0xFFE3EAF4)
    val Field = Color(0xFFF7F9FC)
    val FieldLine = Color(0xFFD9E3F2)
    val Ok = Color(0xFF16A34A)
    val OkDark = Color(0xFF15803D)
    val OkBg = Color(0xFFE6F6EC)
    val OkLine = Color(0xFFBCE6CB)
    val Warn = Color(0xFFD97706)
    val WarnDark = Color(0xFFB45309)
    val WarnBg = Color(0xFFFEF3C7)
    val WarnLine = Color(0xFFFCD34D)
    val Bad = Color(0xFFE11D48)
    val BadDark = Color(0xFFBE123C)
    val BadBg = Color(0xFFFFF1F2)
    val Gray = Color(0xFFEEF2F7)
    val Disabled = Color(0xFFD5DDE8)
    val Teal = Color(0xFF0E7490)
    val Violet = Color(0xFF7C3AED)
}

/** Plus Jakarta Sans (la misma del sistema web), una sola fuente variable con cinco pesos. */
@OptIn(ExperimentalTextApi::class)
val Jakarta = FontFamily(
    Font(R.font.plus_jakarta_sans, FontWeight.Normal, variationSettings = FontVariation.Settings(FontVariation.weight(400))),
    Font(R.font.plus_jakarta_sans, FontWeight.Medium, variationSettings = FontVariation.Settings(FontVariation.weight(500))),
    Font(R.font.plus_jakarta_sans, FontWeight.SemiBold, variationSettings = FontVariation.Settings(FontVariation.weight(600))),
    Font(R.font.plus_jakarta_sans, FontWeight.Bold, variationSettings = FontVariation.Settings(FontVariation.weight(700))),
    Font(R.font.plus_jakarta_sans, FontWeight.ExtraBold, variationSettings = FontVariation.Settings(FontVariation.weight(800))),
)

private fun Typography.withFont(family: FontFamily) = copy(
    displayLarge = displayLarge.copy(fontFamily = family), displayMedium = displayMedium.copy(fontFamily = family),
    displaySmall = displaySmall.copy(fontFamily = family), headlineLarge = headlineLarge.copy(fontFamily = family),
    headlineMedium = headlineMedium.copy(fontFamily = family), headlineSmall = headlineSmall.copy(fontFamily = family),
    titleLarge = titleLarge.copy(fontFamily = family), titleMedium = titleMedium.copy(fontFamily = family),
    titleSmall = titleSmall.copy(fontFamily = family), bodyLarge = bodyLarge.copy(fontFamily = family),
    bodyMedium = bodyMedium.copy(fontFamily = family), bodySmall = bodySmall.copy(fontFamily = family),
    labelLarge = labelLarge.copy(fontFamily = family), labelMedium = labelMedium.copy(fontFamily = family),
    labelSmall = labelSmall.copy(fontFamily = family),
)

@Composable
fun RsuTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = RsuColors.Brand, onPrimary = Color.White, primaryContainer = RsuColors.Brand50, onPrimaryContainer = RsuColors.Brand700,
            background = RsuColors.Bg, onBackground = RsuColors.Ink, surface = Color.White, onSurface = RsuColors.Ink,
            surfaceVariant = RsuColors.Gray, onSurfaceVariant = RsuColors.Muted, outline = RsuColors.FieldLine, error = RsuColors.Bad,
        ),
        typography = Typography().withFont(Jakarta),
        content = content,
    )
}
