package pe.gob.rsu.conductor.ui.history

import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PinDrop
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pe.gob.rsu.conductor.data.model.IncidentType
import pe.gob.rsu.conductor.data.model.TourDetail
import pe.gob.rsu.conductor.ui.appViewModel
import pe.gob.rsu.conductor.ui.tour.icon
import pe.gob.rsu.conductor.ui.components.Avatar
import pe.gob.rsu.conductor.ui.components.crewColor
import pe.gob.rsu.conductor.ui.components.BigButton
import pe.gob.rsu.conductor.ui.components.Dot
import pe.gob.rsu.conductor.ui.components.EmptyState
import pe.gob.rsu.conductor.ui.components.InfoTile
import pe.gob.rsu.conductor.ui.components.LatLng
import pe.gob.rsu.conductor.ui.components.LocalSnackbar
import pe.gob.rsu.conductor.ui.components.RouteMap
import pe.gob.rsu.conductor.ui.components.StatusChip
import pe.gob.rsu.conductor.ui.components.T
import pe.gob.rsu.conductor.ui.components.Tone
import pe.gob.rsu.conductor.ui.theme.RsuColors
import pe.gob.rsu.conductor.util.Fmt
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope

private fun TourDetail.trail(): List<LatLng> = points.map { it.latitude to it.longitude }

/** Dónde ocurrió cada incidencia que tiene ubicación. */
private fun TourDetail.incidentSpots(): List<LatLng> = incidents.mapNotNull { i -> if (i.latitude != null && i.longitude != null) i.latitude to i.longitude else null }

/** Detalle de un recorrido ya realizado: la trayectoria en el mapa, los horarios y la observación. */
@Composable
fun TourDetailScreen(tourId: Long, onBack: () -> Unit, onOpenMap: () -> Unit) {
    val vm = appViewModel(key = "tour_$tourId") { TourDetailViewModel(it, tourId) }
    val s by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()
    val detail = s.detail

    Box(Modifier.fillMaxSize().background(RsuColors.Bg)) {
        when {
            s.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = RsuColors.Brand) }
            detail == null -> Box(Modifier.fillMaxSize().statusBarsPadding()) {
                EmptyState(Icons.Rounded.Route, "No se pudo cargar el recorrido", s.error ?: "Intente de nuevo.", Modifier.align(Alignment.Center))
            }
            else -> {
                // La tarjeta de abajo sube sobre el mapa 34 dp: la ruta se encuadra y la atribución se coloca por encima de ella.
                val cardOverlapPx = (34 * LocalContext.current.resources.displayMetrics.density).toInt()
                RouteMap(
                    Modifier.fillMaxWidth().height(330.dp), trail = detail.trail(), zone = detail.zone.outline, incidents = detail.incidentSpots(),
                    showStart = true, showEnd = true, fitTrail = true, bottomPaddingPx = cardOverlapPx,
                )
                Column(
                    Modifier.fillMaxSize().padding(top = 296.dp).shadow(14.dp, RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                        .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)).background(RsuColors.Surface)
                        .verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 20.dp),
                ) {
                    Box(Modifier.padding(top = 10.dp).size(width = 44.dp, height = 5.dp).clip(RoundedCornerShape(3.dp)).background(RsuColors.Disabled).align(Alignment.CenterHorizontally))
                    Spacer(Modifier.height(14.dp))
                    DetailBody(detail, onOpenMap = onOpenMap, onGoogleMaps = {
                        if (!openInGoogleMaps(context, detail)) scope.launch { snackbar.showSnackbar("No hay una aplicación de mapas disponible.") }
                    })
                    Spacer(Modifier.height(20.dp))
                }
            }
        }

        // Botones flotantes sobre el mapa
        Box(
            Modifier.statusBarsPadding().padding(start = 14.dp, top = 8.dp).size(44.dp).shadow(6.dp, CircleShape).clip(CircleShape)
                .background(RsuColors.Surface).clickable(onClick = onBack),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Volver", tint = RsuColors.Ink) }
        if (detail != null) {
            Box(
                Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(end = 14.dp, top = 8.dp).size(44.dp).shadow(6.dp, CircleShape)
                    .clip(CircleShape).background(RsuColors.Surface).clickable(onClick = onOpenMap),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.Fullscreen, "Ver el mapa completo", tint = RsuColors.Ink) }
        }
    }
}

@Composable
private fun DetailBody(d: TourDetail, onOpenMap: () -> Unit, onGoogleMaps: () -> Unit) {
    val finished = d.finishedAt ?: d.startedAt
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
            Column {
                T(Fmt.dateNumeric(d.localDate), 21, FontWeight.ExtraBold, lineHeight = 26)
                T("${d.zone.name} | ${d.vehicle.name} · ${d.vehicle.plate}", 13, FontWeight.SemiBold, RsuColors.Muted)
            }
            StatusChip("Completado", Tone.Ok, Icons.Rounded.Check)
        }

        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(RsuColors.Bg).padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            TimeCell("INICIO", Fmt.time(d.startedAt), RsuColors.Ok, Modifier.weight(1f))
            TimeCell("FIN", Fmt.time(finished), RsuColors.Bad, Modifier.weight(1f))
            TimeCell("DURACIÓN", Fmt.hoursMinutes(d.durationS), RsuColors.Brand, Modifier.weight(1f))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            InfoTile(Icons.Rounded.Route, Fmt.km(d.distanceM), Modifier.weight(1f), sub = "Distancia")
            InfoTile(Icons.Rounded.Place, d.points.size.toString(), Modifier.weight(1f), sub = "Puntos GPS")
        }
        // Cuánto del recorrido fue en movimiento y cuánto dentro de su zona (el sistema lo calcula; falta si la zona no está dibujada).
        if (d.pausedS > 0 || d.insideZonePct != null) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                InfoTile(Icons.Rounded.DirectionsCar, Fmt.hoursMinutes(d.movingS), Modifier.weight(1f), sub = "En movimiento")
                InfoTile(Icons.Rounded.PinDrop, d.insideZonePct?.let { "$it %" } ?: "—", Modifier.weight(1f), sub = "Dentro de su zona")
            }
        }

        if (d.pauses.isNotEmpty()) {
            DetailSection("PAUSAS") {
                d.pauses.forEach { p ->
                    DetailLine(
                        Icons.Rounded.Pause, p.reasonLabel,
                        "${Fmt.time(p.startedAt)} – ${p.endedAt?.let { Fmt.time(it) } ?: "sin cerrar"} · ${Fmt.hoursMinutes(p.seconds)}",
                        RsuColors.Brand,
                    )
                }
            }
        }

        if (d.incidents.isNotEmpty()) {
            DetailSection("INCIDENCIAS (${d.incidents.size})") {
                d.incidents.forEach { i ->
                    val type = IncidentType.entries.firstOrNull { it.key == i.type }
                    DetailLine(
                        type?.icon() ?: Icons.Rounded.Warning,
                        i.typeLabel,
                        listOfNotNull(Fmt.time(i.reportedAt), i.note?.ifBlank { null }, if (i.hasPhoto) "con foto (se ve en el panel)" else null).joinToString(" · "),
                        RsuColors.Warn,
                    )
                }
            }
        }

        if (d.crew.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                d.crew.forEach { m -> Avatar(m.initials, crewColor(m), 36.dp) }
                Column {
                    val me = d.crew.firstOrNull { it.you }
                    T(if (me != null) "${me.name} (Tú)" else d.crew.first().name, 13, FontWeight.ExtraBold, lineHeight = 17)
                    T(d.crew.filter { !it.you }.joinToString(", ") { it.name }, 12, FontWeight.SemiBold, RsuColors.Muted, lineHeight = 15, maxLines = 2)
                }
            }
        }

        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(RsuColors.WarnSoft).padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            T("OBSERVACIÓN", 11, FontWeight.ExtraBold, RsuColors.WarnDark, letterSpacing = 1f)
            T(d.observation?.ifBlank { null } ?: "Sin observaciones.", 14, FontWeight.SemiBold, lineHeight = 20)
        }

        BigButton("Ver recorrido en mapa", onClick = onOpenMap, icon = Icons.Rounded.Route, height = 52.dp, textSize = 15)
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onGoogleMaps).padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, tint = RsuColors.Brand700, modifier = Modifier.size(16.dp))
            Spacer(Modifier.size(6.dp))
            T("Abrir en Google Maps", 13, FontWeight.ExtraBold, RsuColors.Brand700)
        }
    }
}

/** Un bloque con título (pausas, incidencias). */
@Composable
private fun DetailSection(title: String, content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(RsuColors.Bg).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        T(title, 11, FontWeight.ExtraBold, RsuColors.Muted, letterSpacing = 1f)
        content()
    }
}

@Composable
private fun DetailLine(icon: ImageVector, title: String, detail: String, tint: Color) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
        Box(Modifier.size(30.dp).clip(RoundedCornerShape(10.dp)).background(tint.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(17.dp))
        }
        Column {
            T(title, 14, FontWeight.ExtraBold, lineHeight = 18)
            if (detail.isNotBlank()) T(detail, 12, FontWeight.SemiBold, RsuColors.Muted, lineHeight = 16)
        }
    }
}

@Composable
private fun TimeCell(label: String, value: String, dot: Color, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Dot(dot, 8.dp)
            T(label, 11, FontWeight.Bold, RsuColors.Muted, lineHeight = 14)
        }
        T(value, 19, FontWeight.ExtraBold, lineHeight = 24, maxLines = 1)
    }
}

/** Abre la trayectoria en Google Maps (aplicación o navegador) con hasta 8 puntos intermedios. */
private fun openInGoogleMaps(context: android.content.Context, d: TourDetail): Boolean {
    val pts = d.points
    if (pts.size < 2) return false
    fun fmt(p: pe.gob.rsu.conductor.data.model.TrackPoint) = String.format(java.util.Locale.US, "%.6f,%.6f", p.latitude, p.longitude)
    val step = (pts.size - 1).coerceAtLeast(1) / 9.0
    val waypoints = (1..8).map { pts[(it * step).toInt().coerceIn(1, pts.size - 2)] }.distinctBy { fmt(it) }
    val url = buildString {
        append("https://www.google.com/maps/dir/?api=1&travelmode=driving")
        append("&origin=").append(fmt(pts.first()))
        append("&destination=").append(fmt(pts.last()))
        if (waypoints.isNotEmpty()) append("&waypoints=").append(waypoints.joinToString("%7C") { fmt(it) })
    }
    return try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (e: Exception) {
        false
    }
}

/** El mismo recorrido a pantalla completa. */
@Composable
fun TourMapScreen(tourId: Long, onBack: () -> Unit) {
    val vm = appViewModel(key = "tourmap_$tourId") { TourDetailViewModel(it, tourId) }
    val s by vm.state.collectAsStateWithLifecycle()
    Box(Modifier.fillMaxSize()) {
        RouteMap(
            Modifier.fillMaxSize(), trail = s.detail?.trail().orEmpty(), zone = s.detail?.zone?.outline.orEmpty(), incidents = s.detail?.incidentSpots().orEmpty(),
            showStart = true, showEnd = true, fitTrail = true,
        )
        Box(
            Modifier.statusBarsPadding().padding(start = 14.dp, top = 8.dp).size(44.dp).shadow(6.dp, CircleShape).clip(CircleShape)
                .background(RsuColors.Surface).clickable(onClick = onBack),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Volver", tint = RsuColors.Ink) }
        s.detail?.let { d ->
            Row(
                Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp).shadow(8.dp, RoundedCornerShape(18.dp))
                    .clip(RoundedCornerShape(18.dp)).background(RsuColors.Surface).padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    T("${d.zone.name} · ${Fmt.dateNumeric(d.localDate)}", 14, FontWeight.ExtraBold)
                    T("${Fmt.time(d.startedAt)} – ${Fmt.time(d.finishedAt ?: d.startedAt)} · ${Fmt.km(d.distanceM)}", 12, FontWeight.SemiBold, RsuColors.Muted)
                }
            }
        }
    }
}
