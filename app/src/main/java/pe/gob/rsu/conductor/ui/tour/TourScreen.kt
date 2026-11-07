package pe.gob.rsu.conductor.ui.tour

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.ReportProblem
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Warning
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pe.gob.rsu.conductor.AppContainer
import pe.gob.rsu.conductor.data.model.IncidentDraft
import pe.gob.rsu.conductor.data.model.IncidentType
import pe.gob.rsu.conductor.data.model.PauseReason
import pe.gob.rsu.conductor.data.repo.ApiException
import pe.gob.rsu.conductor.location.ZoneStatus
import pe.gob.rsu.conductor.ui.appViewModel
import pe.gob.rsu.conductor.ui.components.BigButton
import pe.gob.rsu.conductor.ui.components.ButtonStyle
import pe.gob.rsu.conductor.ui.components.CardDialog
import pe.gob.rsu.conductor.ui.components.Dot
import pe.gob.rsu.conductor.ui.components.LocalSnackbar
import pe.gob.rsu.conductor.ui.components.RouteMap
import pe.gob.rsu.conductor.ui.components.SectionLabel
import pe.gob.rsu.conductor.ui.components.StatusChip
import pe.gob.rsu.conductor.ui.components.T
import pe.gob.rsu.conductor.ui.components.Tone
import pe.gob.rsu.conductor.ui.theme.RsuColors
import pe.gob.rsu.conductor.util.Fmt
import pe.gob.rsu.conductor.util.Photos
import java.time.Instant

/** Lo que la pantalla del recorrido espera del sistema: si hay una acción en marcha y cómo va el envío de una incidencia. */
data class TourUiState(
    val busy: Boolean = false,
    val incidentSending: Boolean = false,
    val incidentError: String? = null,
)

class TourViewModel(private val container: AppContainer) : ViewModel() {
    val tracking = container.tracking.state

    private val _ui = MutableStateFlow(TourUiState())
    val ui: StateFlow<TourUiState> = _ui.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    /** Pone el recorrido en pausa en el sistema y deja de registrar la ruta. */
    fun pause(reason: PauseReason) = run("No se pudo poner el recorrido en pausa.") {
        val tourId = container.tracking.state.value.tourId
        val tour = container.repository.pauseTour(tourId, reason)
        container.tracking.pause(tour.pauseReason ?: reason.key, tour.pausedAt?.let(Fmt::millis) ?: System.currentTimeMillis())
    }

    /** Reanuda el recorrido: el sistema dice cuánto suman las pausas ya terminadas. */
    fun resume() = run("No se pudo reanudar el recorrido.") {
        val before = container.tracking.state.value
        val tour = container.repository.resumeTour(before.tourId)
        container.tracking.resume(tour.pausedS - before.pausedBeforeS)
    }

    /** Envía la incidencia con la última ubicación que se tiene. */
    fun report(type: IncidentType, note: String, photo: ByteArray?, clientUuid: String, onSent: () -> Unit) {
        val s = container.tracking.state.value
        viewModelScope.launch {
            _ui.update { it.copy(incidentSending = true, incidentError = null) }
            try {
                container.repository.reportIncident(
                    s.tourId,
                    IncidentDraft(type, note.trim(), s.fix?.latitude, s.fix?.longitude, photo, clientUuid, Instant.now().toString()),
                )
                container.tracking.incidentReported()
                _ui.update { it.copy(incidentSending = false) }
                _messages.tryEmit("Incidencia enviada a la municipalidad.")
                onSent()
            } catch (e: ApiException) {
                _ui.update { it.copy(incidentSending = false, incidentError = e.message ?: "No se pudo enviar la incidencia. Intente de nuevo.") }
            }
        }
    }

    fun clearIncidentError() = _ui.update { it.copy(incidentError = null) }

    private fun run(fallback: String, block: suspend () -> Unit) {
        if (_ui.value.busy) return
        viewModelScope.launch {
            _ui.update { it.copy(busy = true) }
            try {
                block()
            } catch (e: ApiException) {
                _messages.tryEmit(e.message ?: fallback)
            } finally {
                _ui.update { it.copy(busy = false) }
            }
        }
    }
}

/**
 * Recorrido en curso: mapa en vivo con la zona, tiempo transcurrido, pausa, incidencias y el botón para detenerlo. El panel inferior se
 * puede minimizar. Si el vehículo sale de su zona, la pantalla avisa (y vibra una vez).
 */
@Composable
fun TourScreen(onStop: () -> Unit, onGone: () -> Unit) {
    val context = LocalContext.current
    val vm = appViewModel { TourViewModel(it) }
    val t by vm.tracking.collectAsStateWithLifecycle()
    val ui by vm.ui.collectAsStateWithLifecycle()
    val snackbar = LocalSnackbar.current
    var follow by remember { mutableStateOf(true) }
    // El panel de abajo se minimiza para ver el mapa completo (se conserva al girar o volver a la pantalla).
    var expanded by rememberSaveable { mutableStateOf(true) }
    var showPause by remember { mutableStateOf(false) }
    var showIncident by remember { mutableStateOf(false) }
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

    // Avisos del sistema (no se pudo pausar, incidencia enviada...).
    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }

    // Cada vez que el vehículo sale de su zona, vibra una vez.
    LaunchedEffect(t.zoneAlerts) { if (t.zoneAlerts > 0) vibrateOnce(context) }

    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            value = System.currentTimeMillis()
            delay(1000)
        }
    }
    val elapsed = ((now - t.startedAtMillis) / 1000).coerceAtLeast(0)
    val pausedSeconds = t.pausedBeforeS + if (t.paused) ((now - t.pausedAtMillis) / 1000).coerceAtLeast(0) else 0
    val trail = remember(t.pointsCount) { t.trail.map { it.latitude to it.longitude } }
    val fix = t.fix
    val current = fix?.let { it.latitude to it.longitude }
    val preciseGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    val gps = gpsLabel(t, now, preciseGranted)
    val outside = t.zoneStatus == ZoneStatus.OUTSIDE && !t.paused

    Box(Modifier.fillMaxSize().background(RsuColors.Surface)) {
        RouteMap(
            Modifier.fillMaxSize(), trail = trail, current = current, accuracyM = fix?.accuracy, zone = t.zone, zoneFocus = zoneFocus,
            showStart = false, follow = follow, topPaddingPx = topPx, bottomPaddingPx = panelPx, onUserMoved = { follow = false },
        )

        Column(Modifier.align(Alignment.TopCenter), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // Tarjeta superior: zona, vehículo y estado.
            Row(
                Modifier.onSizeChanged { topPx = it.height + (8 * density).toInt() }
                    .statusBarsPadding().padding(start = 14.dp, end = 14.dp, top = 8.dp).fillMaxWidth()
                    .shadow(8.dp, RoundedCornerShape(22.dp)).clip(RoundedCornerShape(22.dp)).background(RsuColors.Surface).padding(12.dp),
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
                if (t.paused) StatusChip("En pausa", Tone.Warn) else StatusChip("En ruta", Tone.Ok)
            }

            // Avisos que no se pueden pasar por alto: en pausa y fuera de la zona.
            AnimatedVisibility(visible = t.paused) {
                Banner(
                    Icons.Rounded.PauseCircle,
                    "En pausa · ${PauseReason.labelOf(t.pauseReason)}",
                    "No se registra la ruta · ${Fmt.clock(((now - t.pausedAtMillis) / 1000).coerceAtLeast(0))}",
                )
            }
            AnimatedVisibility(visible = outside) {
                Banner(
                    Icons.Rounded.Warning,
                    "Salió de su zona",
                    if (t.zoneDistanceM > 0) "Está a unos ${t.zoneDistanceM} m del límite de «${t.title}». Regrese a su zona." else "Regrese a «${t.title}».",
                )
            }
        }

        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
            Column(
                Modifier.align(Alignment.End).padding(end = 16.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                RoundButton(Icons.Rounded.ReportProblem, "Reportar una incidencia", tint = RsuColors.Warn, badge = t.incidentsCount) { showIncident = true }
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
                    .clip(RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)).background(RsuColors.Surface)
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
                            if (pausedSeconds > 0) T("En pausa ${Fmt.clock(pausedSeconds)}", 12, FontWeight.SemiBold, RsuColors.WarnDark)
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
                    val warn = t.uploadFailed || gps.problem || outside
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
                                when {
                                    t.paused -> "Ruta en pausa"
                                    t.uploadFailed -> "Sin conexión: se enviará al reconectar"
                                    outside -> "Fuera de su zona"
                                    else -> "Registrando cada 5 s"
                                },
                                13, FontWeight.ExtraBold, if (warn) RsuColors.WarnDark else RsuColors.OkDark, maxLines = 1,
                            )
                        }
                        Spacer(Modifier.size(8.dp))
                        T(gps.text, 12, FontWeight.Bold, if (warn) RsuColors.WarnDark else RsuColors.OkMuted, maxLines = 1)
                    }
                    if (gps.hint != null) {
                        Spacer(Modifier.height(8.dp))
                        T(gps.hint, 12, FontWeight.SemiBold, if (gps.problem) RsuColors.WarnDark else RsuColors.Muted, lineHeight = 17)
                    }
                    Spacer(Modifier.height(14.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (t.paused) {
                            BigButton(
                                "Reanudar", onClick = vm::resume, modifier = Modifier.weight(1f),
                                style = if (ui.busy) ButtonStyle.Off else ButtonStyle.Go, icon = Icons.Rounded.PlayArrow, textSize = 15,
                            )
                        } else {
                            BigButton(
                                "Pausar", onClick = { showPause = true }, modifier = Modifier.weight(1f),
                                style = if (ui.busy) ButtonStyle.Off else ButtonStyle.Ghost, icon = Icons.Rounded.Pause, textSize = 15,
                            )
                        }
                        BigButton("Detener", onClick = onStop, modifier = Modifier.weight(1f), style = ButtonStyle.Stop, icon = Icons.Rounded.Stop, textSize = 15)
                    }
                    Spacer(Modifier.height(6.dp))
                } else {
                    // Minimizado: queda el reloj, el estado y los botones de pausa y de detener, para ver el mapa casi completo.
                    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            T(Fmt.clock(elapsed), 28, FontWeight.ExtraBold, lineHeight = 34, letterSpacing = -0.5f)
                            val problem = gps.problem || t.uploadFailed || outside
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Dot(if (problem) RsuColors.Warn else RsuColors.Ok, 8.dp)
                                T(
                                    if (outside) "Fuera de su zona" else "${gps.short} · ${Fmt.km(t.distanceM)}", 12, FontWeight.SemiBold,
                                    if (problem) RsuColors.WarnDark else RsuColors.Muted, maxLines = 1,
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (t.paused) {
                                RoundButton(Icons.Rounded.PlayArrow, "Reanudar el recorrido", tint = RsuColors.Ok, enabled = !ui.busy) { vm.resume() }
                            } else {
                                RoundButton(Icons.Rounded.Pause, "Pausar el recorrido", tint = RsuColors.Muted, enabled = !ui.busy) { showPause = true }
                            }
                            StopPill(onStop)
                        }
                    }
                }
            }
        }
    }

    if (showPause) {
        PauseDialog(onDismiss = { showPause = false }, onPick = { reason -> showPause = false; vm.pause(reason) })
    }

    if (showIncident) {
        IncidentSheet(
            sending = ui.incidentSending,
            error = ui.incidentError,
            hasLocation = fix != null,
            onDismiss = { showIncident = false; vm.clearIncidentError(); Photos.cleanup(context) },
            onSend = { type, note, photo, uuid ->
                vm.report(type, note, photo, uuid) {
                    showIncident = false
                    Photos.cleanup(context)
                }
            },
        )
    }
}

/** Velocidad mínima (px/s) del arrastre del asa para minimizar o mostrar el panel. */
private const val DRAG_VELOCITY = 400f

/** Una vibración corta doble: avisa que el vehículo salió de su zona sin que el conductor tenga que mirar la pantalla. */
private fun vibrateOnce(context: Context) {
    runCatching {
        val vibrator = context.getSystemService(Vibrator::class.java) ?: return
        vibrator.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 300, 150, 300), -1))
    }
}

/** Aviso ámbar sobre el mapa. */
@Composable
private fun Banner(icon: ImageVector, title: String, detail: String) {
    Row(
        Modifier.padding(horizontal = 14.dp).fillMaxWidth().shadow(6.dp, RoundedCornerShape(18.dp)).clip(RoundedCornerShape(18.dp))
            .background(RsuColors.WarnBg).border(BorderStroke(1.dp, RsuColors.WarnLine), RoundedCornerShape(18.dp)).padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = RsuColors.WarnDark, modifier = Modifier.size(24.dp))
        Column {
            T(title, 14, FontWeight.ExtraBold, RsuColors.WarnText, lineHeight = 18)
            T(detail, 12, FontWeight.SemiBold, RsuColors.WarnDark, lineHeight = 16)
        }
    }
}

/** Por qué se pausa el recorrido. */
@Composable
private fun PauseDialog(onDismiss: () -> Unit, onPick: (PauseReason) -> Unit) {
    CardDialog(onDismiss = onDismiss) {
        T("Pausar el recorrido", 21, FontWeight.ExtraBold, align = TextAlign.Center, lineHeight = 27)
        Spacer(Modifier.height(6.dp))
        T("Mientras esté en pausa no se registra la ruta. ¿Por qué se detiene?", 14, FontWeight.Medium, RsuColors.Muted, align = TextAlign.Center, lineHeight = 20)
        Spacer(Modifier.height(16.dp))
        PauseReason.entries.forEach { reason ->
            BigButton(reason.label, onClick = { onPick(reason) }, style = ButtonStyle.Ghost, height = 50.dp, textSize = 14)
            Spacer(Modifier.height(8.dp))
        }
        T("Cancelar", 14, FontWeight.ExtraBold, RsuColors.Muted, modifier = Modifier.clickable(onClick = onDismiss).padding(8.dp))
    }
}

@Composable
private fun RoundButton(icon: ImageVector, description: String, tint: Color, badge: Int = 0, enabled: Boolean = true, onClick: () -> Unit) {
    Box {
        Box(
            Modifier.size(46.dp).shadow(6.dp, CircleShape).clip(CircleShape).background(RsuColors.Surface).clickable(enabled = enabled, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, description, tint = if (enabled) tint else RsuColors.Disabled) }
        if (badge > 0) {
            Box(
                Modifier.align(Alignment.TopEnd).size(20.dp).clip(CircleShape).background(RsuColors.Warn),
                contentAlignment = Alignment.Center,
            ) { T(badge.toString(), 11, FontWeight.ExtraBold, Color.White, maxLines = 1) }
        }
    }
}

/** El botón de detener cuando el panel está minimizado. */
@Composable
private fun StopPill(onClick: () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(16.dp)).background(Brush.linearGradient(listOf(RsuColors.Bad, RsuColors.BadDeep)))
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
