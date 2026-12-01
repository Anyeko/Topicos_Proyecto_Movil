package pe.gob.rsu.conductor.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import pe.gob.rsu.conductor.R

/** ¿La app se está viendo en modo oscuro? Lo decide [RsuTheme]; los colores de [RsuColors] se leen de aquí. */
val LocalDarkTheme = compositionLocalOf { false }

@Composable
@ReadOnlyComposable
private fun pick(light: Long, dark: Long): Color = Color(if (LocalDarkTheme.current) dark else light)

/**
 * Paleta del panel web de WALL-E (el sistema RSU), en su versión clara y en una oscura para el turno de noche. Cada color se lee en una
 * función composable: cambia solo al cambiar el tema, sin tocar las pantallas.
 *
 * Los extremos de los degradados de los botones y las cabeceras ([BrandDeep], [OkDeep], [BadDeep]) son iguales en los dos temas: ahí
 * el texto siempre es blanco. Los colores «Dark» y «700» se usan como TEXTO sobre fondos claros u oscuros y por eso se aclaran en
 * el tema oscuro.
 */
object RsuColors {
    // Marca
    val Navy: Color @Composable @ReadOnlyComposable get() = pick(0xFF002F5A, 0xFF04192F)
    val Brand700: Color @Composable @ReadOnlyComposable get() = pick(0xFF025A8A, 0xFF8FCBF0)
    val Brand: Color @Composable @ReadOnlyComposable get() = pick(0xFF0372AE, 0xFF2F95D1)
    val Brand50: Color @Composable @ReadOnlyComposable get() = pick(0xFFE8F2FA, 0xFF12304A)
    val Brand200: Color @Composable @ReadOnlyComposable get() = pick(0xFFBBD9EE, 0xFF1F4D70)

    // Superficies y texto
    val Bg: Color @Composable @ReadOnlyComposable get() = pick(0xFFF3F6FB, 0xFF0B1220)
    val Surface: Color @Composable @ReadOnlyComposable get() = pick(0xFFFFFFFF, 0xFF131D31)
    val Ink: Color @Composable @ReadOnlyComposable get() = pick(0xFF0B2A4A, 0xFFE8EEF8)
    val Text: Color @Composable @ReadOnlyComposable get() = pick(0xFF334155, 0xFFC8D3E3)
    val Muted: Color @Composable @ReadOnlyComposable get() = pick(0xFF64748B, 0xFF93A4BC)
    val Soft: Color @Composable @ReadOnlyComposable get() = pick(0xFF94A3B8, 0xFF6F819B)
    val Line: Color @Composable @ReadOnlyComposable get() = pick(0xFFE3EAF4, 0xFF22324B)
    val Field: Color @Composable @ReadOnlyComposable get() = pick(0xFFF7F9FC, 0xFF182540)
    val FieldLine: Color @Composable @ReadOnlyComposable get() = pick(0xFFD9E3F2, 0xFF2C3F5E)
    val Gray: Color @Composable @ReadOnlyComposable get() = pick(0xFFEEF2F7, 0xFF1A2740)
    val Disabled: Color @Composable @ReadOnlyComposable get() = pick(0xFFD5DDE8, 0xFF2B3A52)
    val NavIdle: Color @Composable @ReadOnlyComposable get() = pick(0xFF8795AB, 0xFF7C8CA6)

    // Estados
    val Ok: Color @Composable @ReadOnlyComposable get() = pick(0xFF16A34A, 0xFF22B25A)
    val OkDark: Color @Composable @ReadOnlyComposable get() = pick(0xFF15803D, 0xFF4ADE80)
    val OkBg: Color @Composable @ReadOnlyComposable get() = pick(0xFFE6F6EC, 0xFF0F2B1E)
    val OkLine: Color @Composable @ReadOnlyComposable get() = pick(0xFFBCE6CB, 0xFF1E5A3A)
    val OkMuted: Color @Composable @ReadOnlyComposable get() = pick(0xFF3F8F5E, 0xFF6EE7A0)
    val Warn: Color @Composable @ReadOnlyComposable get() = pick(0xFFD97706, 0xFFF59E0B)
    val WarnDark: Color @Composable @ReadOnlyComposable get() = pick(0xFFB45309, 0xFFFBBF24)
    val WarnBg: Color @Composable @ReadOnlyComposable get() = pick(0xFFFEF3C7, 0xFF33260A)
    val WarnLine: Color @Composable @ReadOnlyComposable get() = pick(0xFFFCD34D, 0xFF7A5A12)
    val WarnText: Color @Composable @ReadOnlyComposable get() = pick(0xFF92400E, 0xFFFDE68A)
    val WarnSoft: Color @Composable @ReadOnlyComposable get() = pick(0xFFFFFBEB, 0xFF2A2108)
    val Bad: Color @Composable @ReadOnlyComposable get() = pick(0xFFE11D48, 0xFFF43F5E)
    val BadDark: Color @Composable @ReadOnlyComposable get() = pick(0xFFBE123C, 0xFFFB7185)
    val BadBg: Color @Composable @ReadOnlyComposable get() = pick(0xFFFFF1F2, 0xFF3A121C)
    val BadLine: Color @Composable @ReadOnlyComposable get() = pick(0xFFFBCFD8, 0xFF5B2331)

    // Iguales en los dos temas
    val BrandDeep = Color(0xFF025A8A)
    val OkDeep = Color(0xFF15803D)
    val BadDeep = Color(0xFFBE123C)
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
fun RsuTheme(dark: Boolean = false, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalDarkTheme provides dark) {
        val scheme = if (dark) {
            darkColorScheme(
                primary = RsuColors.Brand, onPrimary = Color.White, primaryContainer = RsuColors.Brand50, onPrimaryContainer = RsuColors.Brand700,
                background = RsuColors.Bg, onBackground = RsuColors.Ink, surface = RsuColors.Surface, onSurface = RsuColors.Ink,
                surfaceVariant = RsuColors.Gray, onSurfaceVariant = RsuColors.Muted, outline = RsuColors.FieldLine, error = RsuColors.Bad,
            )
        } else {
            lightColorScheme(
                primary = RsuColors.Brand, onPrimary = Color.White, primaryContainer = RsuColors.Brand50, onPrimaryContainer = RsuColors.Brand700,
                background = RsuColors.Bg, onBackground = RsuColors.Ink, surface = RsuColors.Surface, onSurface = RsuColors.Ink,
                surfaceVariant = RsuColors.Gray, onSurfaceVariant = RsuColors.Muted, outline = RsuColors.FieldLine, error = RsuColors.Bad,
            )
        }
        MaterialTheme(colorScheme = scheme, typography = Typography().withFont(Jakarta), content = content)
    }
}

/** Cómo se elige el tema: según la hora, siempre claro o siempre oscuro (se cambia en el Perfil). */
enum class ThemeMode(val key: String, val label: String) {
    AUTO("auto", "Automático"),
    LIGHT("light", "Claro"),
    DARK("dark", "Oscuro"),
    ;

    companion object {
        fun fromKey(key: String?): ThemeMode = entries.firstOrNull { it.key == key } ?: AUTO
    }
}

/** El turno de noche: de 22:00 a 06:00 la app pasa sola al tema oscuro (si el modo es «Automático»). */
object NightClock {
    const val NIGHT_STARTS_AT = 22
    const val NIGHT_ENDS_AT = 6

    fun isNight(hour: Int): Boolean = hour >= NIGHT_STARTS_AT || hour < NIGHT_ENDS_AT

    fun useDark(mode: ThemeMode, hour: Int): Boolean = when (mode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.AUTO -> isNight(hour)
    }
}
