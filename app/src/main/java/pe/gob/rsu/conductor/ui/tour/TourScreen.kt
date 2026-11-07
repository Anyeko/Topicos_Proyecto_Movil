package pe.gob.rsu.conductor.ui.tour

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LocalShipping
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import pe.gob.rsu.conductor.AppContainer
import pe.gob.rsu.conductor.ui.appViewModel
import pe.gob.rsu.conductor.ui.components.BigButton
import pe.gob.rsu.conductor.ui.components.ButtonStyle
import pe.gob.rsu.conductor.ui.components.Dot
import pe.gob.rsu.conductor.ui.components.RouteMap
import pe.gob.rsu.conductor.ui.components.SectionLabel
import pe.gob.rsu.conductor.ui.components.StatusChip
import pe.gob.rsu.conductor.ui.components.T
import pe.gob.rsu.conductor.ui.components.Tone
import pe.gob.rsu.conductor.ui.theme.RsuColors
import pe.gob.rsu.conductor.util.Fmt

class TourViewModel(container: AppContainer) : ViewModel() {
    val tracking = container.tracking.state
}

/** Recorrido en curso: mapa en vivo, tiempo transcurrido y el botón para detenerlo. */
@Composable
fun TourScreen(onStop: () -> Unit, onGone: () -> Unit) {
    val vm = appViewModel { TourViewModel(it) }
    val t by vm.tracking.collectAsStateWithLifecycle()
    var follow by remember { mutableStateOf(true) }

    // El recorrido solo termina con «Detener recorrido»: el botón atrás no lo cierra.
    BackHandler { }
    LaunchedEffect(t.active) { if (!t.active) onGone() }

    val elapsed by produceState(0L, t.startedAtMillis) {
        while (true) {
            value = (System.currentTimeMillis() - t.startedAtMillis) / 1000
            delay(1000)
        }
    }
    val trail = remember(t.pointsCount) { t.trail.map { it.latitude to it.longitude } }
    val current = t.last?.let { it.latitude to it.longitude }

    Box(Modifier.fillMaxSize().background(Color.White)) {
        RouteMap(
            Modifier.fillMaxSize(), trail = trail, current = current, showStart = false, follow = follow,
            onUserMoved = { follow = false },
        )

        // Tarjeta superior: zona, vehículo y estado.
        Row(
            Modifier.statusBarsPadding().padding(start = 14.dp, end = 14.dp, top = 8.dp).fillMaxWidth()
                .shadow(8.dp, RoundedCornerShape(22.dp)).clip(RoundedCornerShape(22.dp)).background(Color.White).padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(RsuColors.Brand50), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.LocalShipping, null, tint = RsuColors.Brand, modifier = Modifier.size(22.dp))
                }
                Column {
                    T(t.title.ifBlank { "Recorrido" }, 17, FontWeight.ExtraBold, lineHeight = 21, maxLines = 1)
                    T("Recorrido en curso", 12, FontWeight.SemiBold, RsuColors.Muted)
                }
            }
            StatusChip("En ruta", Tone.Ok)
        }

        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
            Box(
                Modifier.align(Alignment.End).padding(end = 16.dp, bottom = 12.dp).size(46.dp).shadow(6.dp, CircleShape).clip(CircleShape)
                    .background(Color.White).clickable { follow = true },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.MyLocation, "Centrar en mi ubicación", tint = if (follow) RsuColors.Brand else RsuColors.Muted) }

            Column(
                Modifier.fillMaxWidth().shadow(14.dp, RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp))
                    .clip(RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)).background(Color.White)
                    .navigationBarsPadding().padding(horizontal = 20.dp, vertical = 10.dp),
            ) {
                Box(Modifier.size(width = 44.dp, height = 5.dp).clip(RoundedCornerShape(3.dp)).background(RsuColors.Disabled).align(Alignment.CenterHorizontally))
                Spacer(Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
                    Column {
                        SectionLabel("TIEMPO TRANSCURRIDO")
                        T(Fmt.clock(elapsed), 40, FontWeight.ExtraBold, lineHeight = 48, letterSpacing = -1f)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        T("Inició a las", 12, FontWeight.SemiBold, RsuColors.Muted)
                        T(Fmt.timeOf(t.startedAtMillis), 18, FontWeight.ExtraBold)
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatTile(Icons.Rounded.Place, t.pointsCount.toString(), "Puntos", Modifier.weight(1f))
                    StatTile(Icons.Rounded.Route, Fmt.km(t.distanceM), "Distancia", Modifier.weight(1f))
                    StatTile(Icons.Rounded.Speed, "${t.speedKmh.toInt()} km/h", "Velocidad", Modifier.weight(1f))
                }
                Spacer(Modifier.height(12.dp))
                val warn = t.uploadFailed
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (warn) RsuColors.WarnBg else RsuColors.OkBg)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
                        Dot(if (warn) RsuColors.Warn else RsuColors.Ok, 9.dp)
                        T(
                            if (warn) "Sin conexión: se enviará al reconectar" else "Registrando cada 5 s", 13, FontWeight.ExtraBold,
                            if (warn) RsuColors.WarnDark else RsuColors.OkDark, maxLines = 1,
                        )
                    }
                    T(
                        t.last?.let { Fmt.coords(it.latitude, it.longitude) } ?: "Buscando GPS…", 12, FontWeight.Bold,
                        if (warn) RsuColors.WarnDark else Color(0xFF3F8F5E), maxLines = 1,
                    )
                }
                Spacer(Modifier.height(14.dp))
                BigButton("Detener recorrido", onClick = onStop, style = ButtonStyle.Stop, icon = Icons.Rounded.Stop)
                Spacer(Modifier.height(6.dp))
            }
        }
    }
}

@Composable
private fun StatTile(icon: ImageVector, value: String, label: String, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(RsuColors.Bg).padding(horizontal = 12.dp, vertical = 10.dp)) {
        Box(Modifier.size(30.dp).clip(RoundedCornerShape(10.dp)).background(RsuColors.Brand.copy(alpha = 0.1f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = RsuColors.Brand, modifier = Modifier.size(17.dp))
        }
        Spacer(Modifier.height(6.dp))
        T(value, 16, FontWeight.ExtraBold, lineHeight = 20, maxLines = 1)
        T(label, 11, FontWeight.SemiBold, RsuColors.Muted, lineHeight = 14)
    }
}
