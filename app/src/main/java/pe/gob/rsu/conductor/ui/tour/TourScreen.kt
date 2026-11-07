package pe.gob.rsu.conductor.ui.tour

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.LocalShipping
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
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

/** Recorrido en curso: mapa en vivo con la zona, tiempo transcurrido y el botón para detenerlo. El panel inferior se puede minimizar. */
@Composable
fun TourScreen(onStop: () -> Unit, onGone: () -> Unit) {
    val context = LocalContext.current
    val vm = appViewModel { TourViewModel(it) }
    val t by vm.tracking.collectAsStateWithLifecycle()
    var follow by remember { mutableStateOf(true) }
    // El panel de abajo se minimiza para ver el mapa completo (se conserva al girar o volver a la pantalla).
    var expanded by rememberSaveable { mutableStateOf(true) }
    // Lo que tapan la tarjeta de arriba y el panel de abajo, para que la zona se vea completa fuera de ellos.
    var topPx by remember { mutableIntStateOf(0) }
    var panelPx by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current.density
    // Sin ubicación todavía, el mapa muestra la zona completa; el botón de la zona la vuelve a enfocar. Se espera a conocer el
    // tamaño de las tarjetas para encuadrarla bien.
    var zoneFocus by remember { mutableIntStateOf(0) }
    val measured = topPx > 0 && panelPx > 0
    LaunchedEffect(measured) { if (measured && t.fix == null) zoneFocus++ }

    // El recorrido solo termina con «Detener recorrido»: el botón atrás no lo cierra.
    BackHandler { }
    LaunchedEffect(t.active) { if (!t.active) onGone() }

    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            value = System.currentTimeMillis()
            delay(1000)
        }
    }
    val elapsed = ((now - t.startedAtMillis) / 1000).coerceAtLeast(0)
    val trail = remember(t.pointsCount) { t.trail.map { it.latitude to it.longitude } }
    val fix = t.fix
    val current = fix?.let { it.latitude to it.longitude }
    val preciseGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    val gps = gpsLabel(t, now, preciseGranted)

    Box(Modifier.fillMaxSize().background(Color.White)) {
        RouteMap(
            Modifier.fillMaxSize(), trail = trail, current = current, accuracyM = fix?.accuracy, zone = t.zone, zoneFocus = zoneFocus,
            showStart = false, follow = follow, topPaddingPx = topPx, bottomPaddingPx = panelPx, onUserMoved = { follow = false },
        )

        // Tarjeta superior: zona, vehículo y estado.
        Row(
            Modifier.onSizeChanged { topPx = it.height + (8 * density).toInt() }
                .statusBarsPadding().padding(start = 14.dp, end = 14.dp, top = 8.dp).fillMaxWidth()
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
            Column(
                Modifier.align(Alignment.End).padding(end = 16.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (t.zone.isNotEmpty()) {
                    RoundButton(Icons.Rounded.Map, "Ver la zona completa", tint = RsuColors.Ok) {
                        follow = false
                        zoneFocus++
                    }
                }
                RoundButton(Icons.Rounded.MyLocation, "Centrar en mi ubicación", tint = if (follow) RsuColors.Brand else RsuColors.Muted) {
                    follow = true
                }
            }

            Column(
                Modifier.fillMaxWidth().onSizeChanged { panelPx = it.height }
                    .shadow(14.dp, RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp))
                    .clip(RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)).background(Color.White)
                    .navigationBarsPadding().padding(horizontal = 20.dp, vertical = 4.dp)
                    .animateContentSize(),
            ) {
                // Asa: tocarla o arrastrarla hacia abajo/arriba minimiza o muestra el detalle.
                Box(
                    Modifier.fillMaxWidth()
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { expanded = !expanded }
                        .draggable(
                            rememberDraggableState { }, Orientation.Vertical,
                            onDragStopped = { velocity ->
                                if (velocity > DRAG_VELOCITY) expanded = false else if (velocity < -DRAG_VELOCITY) expanded = true
                            },
                        )
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(Modifier.size(width = 44.dp, height = 5.dp).clip(RoundedCornerShape(3.dp)).background(RsuColors.Disabled))
                    Icon(
                        if (expanded) Icons.Rounded.KeyboardArrowDown else Icons.Rounded.KeyboardArrowUp,
                        if (expanded) "Minimizar el detalle" else "Mostrar el detalle",
                        tint = RsuColors.Muted, modifier = Modifier.align(Alignment.CenterEnd).size(24.dp),
                    )
                }

                if (expanded) {
                    Spacer(Modifier.height(6.dp))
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
                    val warn = t.uploadFailed || gps.problem
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (warn) RsuColors.WarnBg else RsuColors.OkBg)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            Modifier.weight(1f, fill = false),
                            horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Dot(if (warn) RsuColors.Warn else RsuColors.Ok, 9.dp)
                            T(
                                if (t.uploadFailed) "Sin conexión: se enviará al reconectar" else "Registrando cada 5 s", 13, FontWeight.ExtraBold,
                                if (warn) RsuColors.WarnDark else RsuColors.OkDark, maxLines = 1,
                            )
                        }
                        Spacer(Modifier.size(8.dp))
                        T(gps.text, 12, FontWeight.Bold, if (warn) RsuColors.WarnDark else Color(0xFF3F8F5E), maxLines = 1)
                    }
                    if (gps.hint != null) {
                        Spacer(Modifier.height(8.dp))
                        T(gps.hint, 12, FontWeight.SemiBold, if (gps.problem) RsuColors.WarnDark else RsuColors.Muted, lineHeight = 17)
                    }
                    Spacer(Modifier.height(14.dp))
                    BigButton("Detener recorrido", onClick = onStop, style = ButtonStyle.Stop, icon = Icons.Rounded.Stop)
                    Spacer(Modifier.height(6.dp))
                } else {
                    // Minimizado: queda el reloj, el estado del GPS y el botón de detener, para ver el mapa casi completo.
                    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column {
                            T(Fmt.clock(elapsed), 28, FontWeight.ExtraBold, lineHeight = 34, letterSpacing = -0.5f)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Dot(if (gps.problem || t.uploadFailed) RsuColors.Warn else RsuColors.Ok, 8.dp)
                                T(
                                    "${gps.short} · ${Fmt.km(t.distanceM)}", 12, FontWeight.SemiBold,
                                    if (gps.problem || t.uploadFailed) RsuColors.WarnDark else RsuColors.Muted, maxLines = 1,
                                )
                            }
                        }
                        StopPill(onStop)
                    }
                }
            }
        }
    }
}

/** Velocidad mínima (px/s) del arrastre del asa para minimizar o mostrar el panel. */
private const val DRAG_VELOCITY = 400f

@Composable
private fun RoundButton(icon: ImageVector, description: String, tint: Color, onClick: () -> Unit) {
    Box(
        Modifier.size(46.dp).shadow(6.dp, CircleShape).clip(CircleShape).background(Color.White).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, description, tint = tint) }
}

/** El botón de detener cuando el panel está minimizado. */
@Composable
private fun StopPill(onClick: () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(16.dp)).background(Brush.linearGradient(listOf(RsuColors.Bad, RsuColors.BadDark)))
            .clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Stop, null, tint = Color.White, modifier = Modifier.size(20.dp))
        T("Detener", 14, FontWeight.ExtraBold, Color.White)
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
