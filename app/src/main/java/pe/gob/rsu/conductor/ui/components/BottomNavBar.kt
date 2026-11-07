package pe.gob.rsu.conductor.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import pe.gob.rsu.conductor.ui.theme.RsuColors

data class NavTab(val route: String, val label: String, val icon: ImageVector)

/** Barra inferior con las cuatro secciones: Hoy, Programaciones, Historial y Perfil. */
@Composable
fun BottomNavBar(tabs: List<NavTab>, currentRoute: String?, onSelect: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().background(RsuColors.Surface)) {
        HorizontalDivider(color = RsuColors.Line)
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().height(70.dp).padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            tabs.forEach { tab ->
                val selected = tab.route == currentRoute
                val color = if (selected) RsuColors.Brand else RsuColors.NavIdle
                Column(
                    Modifier.weight(1f).clickable(remember { MutableInteractionSource() }, null) { onSelect(tab.route) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Box(
                        Modifier.width(58.dp).height(30.dp).clip(RoundedCornerShape(15.dp))
                            .background(if (selected) RsuColors.Brand50 else Color.Transparent),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(tab.icon, null, tint = color, modifier = Modifier.size(22.dp))
                    }
                    T(tab.label, 11, FontWeight.Bold, color, lineHeight = 13)
                }
            }
        }
    }
}
