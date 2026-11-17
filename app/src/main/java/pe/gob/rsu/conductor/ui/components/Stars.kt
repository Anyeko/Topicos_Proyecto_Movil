package pe.gob.rsu.conductor.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.StarHalf
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import pe.gob.rsu.conductor.ui.theme.RsuColors
import pe.gob.rsu.conductor.util.Fmt

/** El amarillo de las estrellas: igual en los dos temas (sobre fondo claro y oscuro se lee bien). */
val StarColor = Color(0xFFF5B301)

/**
 * Cinco estrellas. Con [onSelect] se pueden tocar (para calificar); sin él solo muestran la calificación, con media estrella si el
 * promedio cae a mitad de camino.
 */
@Composable
fun StarRow(value: Double, modifier: Modifier = Modifier, size: Dp = 20.dp, spacing: Dp = 2.dp, onSelect: ((Int) -> Unit)? = null) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(spacing), verticalAlignment = Alignment.CenterVertically) {
        for (i in 1..5) {
            val icon = when {
                value >= i - 0.25 -> Icons.Rounded.Star
                value >= i - 0.75 -> Icons.Rounded.StarHalf
                else -> Icons.Rounded.StarBorder
            }
            val star = if (onSelect != null) Modifier.size(size).clickable { onSelect(i) } else Modifier.size(size)
            Icon(icon, "$i de 5 estrellas", tint = if (icon == Icons.Rounded.StarBorder) RsuColors.Soft else StarColor, modifier = star)
        }
    }
}

/** «★ 4.5 (124)» para las listas: el promedio de los vecinos y cuántos calificaron. */
@Composable
fun RatingBadge(average: Double?, count: Int, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.Star, null, tint = if (average == null) RsuColors.Soft else StarColor, modifier = Modifier.size(17.dp))
        T(Fmt.rating(average, count), 13, FontWeight.ExtraBold, if (average == null) RsuColors.Muted else RsuColors.Ink)
    }
}
