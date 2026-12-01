package pe.gob.rsu.conductor.ui.follow

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.LocalShipping
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import pe.gob.rsu.conductor.R
import pe.gob.rsu.conductor.RsuApp
import pe.gob.rsu.conductor.data.model.TourFollow
import pe.gob.rsu.conductor.ui.appViewModel
import pe.gob.rsu.conductor.ui.components.BigButton
import pe.gob.rsu.conductor.ui.components.ButtonStyle
import pe.gob.rsu.conductor.ui.components.Dot
import pe.gob.rsu.conductor.ui.components.EmptyState
import pe.gob.rsu.conductor.ui.components.LatLng
import pe.gob.rsu.conductor.ui.components.LocalSnackbar
import pe.gob.rsu.conductor.ui.components.MapRoundButton
import pe.gob.rsu.conductor.ui.components.MapSheetToggle
import pe.gob.rsu.conductor.ui.components.MapWithSheet
import pe.gob.rsu.conductor.ui.components.RouteMap
import pe.gob.rsu.conductor.ui.components.StarRow
import pe.gob.rsu.conductor.ui.components.StatusChip
import pe.gob.rsu.conductor.ui.components.T
import pe.gob.rsu.conductor.ui.components.Tone
import pe.gob.rsu.conductor.ui.components.rememberMapSheetState
import pe.gob.rsu.conductor.ui.components.rememberLocationRequester
import pe.gob.rsu.conductor.ui.theme.RsuColors
import pe.gob.rsu.conductor.util.Fmt

/** Cada cuánto se vuelve a consultar el recorrido en vivo (la última posición que guardó la app del conductor). */
private const val POLL_MS = 5_000L

/** Pasados estos segundos sin recibir nada de la app del conductor (y sin estar en pausa) se avisa «sin señal reciente». */
private const val SIGNAL_LOST_AFTER_S = 120L

/**
 * El recorrido de la zona en el mapa, en vivo o ya terminado: la ruta que va haciendo el camión, dónde está y los datos del servicio.
 * Lo ve el ciudadano (que al terminar lo califica) y el ayudante (que solo mira el de su cuadrilla).
 */
@Composable
fun FollowScreen(tourId: Long, kind: FollowKind, onBack: () -> Unit, onRate: (Long) -> Unit) {
    val vm = appViewModel(key = "follow_${kind}_$tourId") { FollowViewModel(it, tourId, kind) }
    val s by vm.state.collectAsStateWithLifecycle()
    val tour = s.tour
    val live = tour?.isLive == true
    val context = LocalContext.current
    val container = remember { (context.applicationContext as RsuApp).container }
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()

    // Cada 5 segundos mientras la pantalla está a la vista y el recorrido sigue en curso; si ya terminó, una sola consulta.
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(live, lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            vm.refresh()
            while (live) {
                delay(POLL_MS)
                vm.refresh()
            }
        }
    }

    // El reloj de «En curso» avanza cada segundo entre una consulta y la siguiente.
    val now by produceState(System.currentTimeMillis(), live) {
        while (live) {
            value = System.currentTimeMillis()
            delay(1_000)
        }
    }
    val elapsed = tour?.let { if (it.isFinished) it.elapsedS else it.elapsedS + (now - s.fetchedAtMillis) / 1000 } ?: 0L

    // «Tu ubicación»: solo si la persona lo pide (el botón del mapa) y concede el permiso.
    var me by remember { mutableStateOf<LatLng?>(null) }
    var showMe by remember { mutableStateOf(false) }
    var centerWhenFound by remember { mutableStateOf(false) }
    var centerOn by remember { mutableStateOf<LatLng?>(null) }
    var centerTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(showMe) {
        if (showMe) container.locationSource.updates(5_000).collect { me = it.latitude to it.longitude }
    }
    LaunchedEffect(me, centerWhenFound) {
        val here = me
        if (centerWhenFound && here != null) {
            centerOn = here
            centerTick++
            centerWhenFound = false
        }
    }
    val askLocation = rememberLocationRequester(
        onGranted = {
            if (!container.locationSource.enabled()) scope.launch { snackbar.showSnackbar("Encienda la ubicación del teléfono para ver dónde está usted.") }
            showMe = true
            centerWhenFound = true
        },
        onDenied = { scope.launch { snackbar.showSnackbar("Sin el permiso de ubicación no se puede mostrar dónde está usted.") } },
    )

    val trail = s.points.map { it.latitude to it.longitude }
    val truck: LatLng? = if (live) (tour?.position?.let { it.latitude to it.longitude } ?: trail.lastOrNull()) else null
    val sheet = rememberMapSheetState()
    val sheetTitle = when {
        tour == null -> ""
        live -> "${tour.zone.name} · ${if (tour.isPaused) "En pausa" else "En curso"}"
        else -> "${tour.zone.name} · ${Fmt.dateNumeric(tour.localDate)}"
    }

    // El mapa ocupa toda la pantalla y el panel de datos se minimiza sobre él: no se abre otra pantalla ni cambia el tamaño del mapa.
    Box(Modifier.fillMaxSize().background(RsuColors.Bg)) {
        MapWithSheet(
            state = sheet,
            title = sheetTitle,
            map = { bottomPx, ready ->
                RouteMap(
                    Modifier.fillMaxSize(), trail = trail, zone = tour?.zone?.outline.orEmpty(), current = me, truck = truck,
                    showStart = true, showEnd = !live, fitTrail = ready, bottomPaddingPx = bottomPx, centerOn = centerOn, centerTick = centerTick,
                )
            },
            floating = {
                MapRoundButton(Icons.AutoMirrored.Rounded.ArrowBack, "Volver", onBack, Modifier.statusBarsPadding().padding(start = 14.dp, top = 8.dp))
                Column(
                    Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(end = 14.dp, top = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    MapSheetToggle(sheet)
                    MapRoundButton(Icons.Rounded.MyLocation, "Mi ubicación", askLocation)
                    if (truck != null) {
                        MapRoundButton(Icons.Rounded.LocalShipping, "Ver el camión", {
                            centerOn = truck
                            centerTick++
                        })
                    }
                }
            },
        ) {
            when {
                tour != null && live -> LiveBody(tour, elapsed, s.offline, s.updatedAt, routeVisible = kind == FollowKind.STAFF)
                tour != null -> FinishedBody(tour, kind, onRate)
                s.loading -> Box(Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = RsuColors.Brand) }
                else -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    EmptyState(Icons.Rounded.Route, "No se pudo cargar el recorrido", s.error ?: "Intente de nuevo.")
                    BigButton("Reintentar", onClick = vm::refresh, icon = Icons.Rounded.Refresh, height = 48.dp, textSize = 14)
                }
            }
        }
    }
}

// ---- En curso ---------------------------------------------------------------------------------------------------------

@Composable
private fun LiveBody(t: TourFollow, elapsedS: Long, offline: Boolean, updatedAt: java.time.LocalTime?, routeVisible: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.clip(RoundedCornerShape(50)).background(if (t.isPaused) RsuColors.WarnBg else RsuColors.OkBg).padding(horizontal = 12.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                Dot(if (t.isPaused) RsuColors.Warn else RsuColors.Ok, 9.dp)
                T(if (t.isPaused) "En pausa" else "En curso", 13, FontWeight.ExtraBold, if (t.isPaused) RsuColors.WarnDark else RsuColors.OkDark)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Schedule, null, tint = RsuColors.Brand, modifier = Modifier.size(20.dp))
                T(Fmt.clock(elapsedS), 20, FontWeight.ExtraBold, lineHeight = 24)
            }
        }

        Info(Icons.Rounded.Place, "Zona", t.zone.name)
        Info(Icons.Rounded.LocalShipping, "Vehículo", "${t.vehicle.name} (${t.vehicle.plate})")
        Info(Icons.Rounded.Schedule, "Turno", Fmt.shift(t.schedule.name, t.schedule.start, t.schedule.end))

        SignalNote(t)

        // Qué es cada cosa del mapa.
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(RsuColors.Bg).padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
        ) {
            LegendItem("Tu ubicación") { Dot(RsuColors.Brand, 12.dp) }
            LegendItem("Camión") { androidx.compose.foundation.Image(painterResource(R.drawable.ic_pin_truck), null, Modifier.size(22.dp)) }
            // El vecino ve solo dónde está el camión ahora; la ruta que hizo la ve el personal y, al terminar, el historial.
            if (routeVisible) LegendItem("Recorrido") { Box(Modifier.size(width = 20.dp, height = 4.dp).clip(RoundedCornerShape(2.dp)).background(RsuColors.Brand)) }
        }

        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (offline) RsuColors.WarnBg else RsuColors.Brand50).padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(if (offline) Icons.Rounded.WifiOff else Icons.Rounded.Route, null, tint = if (offline) RsuColors.WarnDark else RsuColors.Brand700, modifier = Modifier.size(20.dp))
            Column {
                T(
                    if (offline) "Sin conexión: se reintenta solo" else if (routeVisible) "Recorrido en tiempo real" else "Posición del camión en tiempo real",
                    13, FontWeight.ExtraBold, if (offline) RsuColors.WarnText else RsuColors.Brand700,
                )
                // Cada cuánto se consulta es un detalle técnico: solo el personal lo ve; al vecino basta con saber que es en tiempo real.
                if (routeVisible) {
                    T(
                        if (updatedAt != null) "Se actualiza cada 5 s · última vez %02d:%02d:%02d".format(updatedAt.hour, updatedAt.minute, updatedAt.second) else "Se actualiza cada 5 s",
                        11, FontWeight.SemiBold, RsuColors.Muted, lineHeight = 14,
                    )
                }
            }
        }
    }
}

/** Avisa si el camión lleva rato sin enviar nada (no es lo mismo que estar parado: parado la app sigue enviando). */
@Composable
private fun SignalNote(t: TourFollow) {
    if (t.isPaused) return
    val seconds = Fmt.secondsSince(t.signalAt)
    when {
        t.position == null -> Note("Todavía no hay una posición del camión. Aparecerá cuando su conductor la envíe.")
        seconds != null && seconds > SIGNAL_LOST_AFTER_S -> Note("Sin señal reciente del camión (hace ${seconds / 60} min). Se muestra su última posición.")
    }
}

@Composable
private fun Note(text: String) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(RsuColors.WarnSoft).padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.WifiOff, null, tint = RsuColors.WarnDark, modifier = Modifier.size(18.dp))
        T(text, 12, FontWeight.SemiBold, RsuColors.WarnText, lineHeight = 17)
    }
}

@Composable
private fun LegendItem(label: String, icon: @Composable () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        icon()
        T(label, 11, FontWeight.Bold, RsuColors.Muted, lineHeight = 14)
    }
}

// ---- Terminado --------------------------------------------------------------------------------------------------------

@Composable
private fun FinishedBody(t: TourFollow, kind: FollowKind, onRate: (Long) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
            Column {
                T(Fmt.dateNumeric(t.localDate), 21, FontWeight.ExtraBold, lineHeight = 26)
                T("Turno: " + Fmt.shift(t.schedule.name, t.schedule.start, t.schedule.end), 13, FontWeight.SemiBold, RsuColors.Muted)
            }
            StatusChip("Finalizado", Tone.Ok, Icons.Rounded.Check)
        }

        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(RsuColors.Bg).padding(14.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TimeCell("INICIO", Fmt.time(t.startedAt), RsuColors.Ok, Modifier.weight(1f))
            TimeCell("FIN", Fmt.time(t.finishedAt ?: t.startedAt), RsuColors.Bad, Modifier.weight(1f))
            TimeCell("DURACIÓN", Fmt.hoursMinutes(t.elapsedS), RsuColors.Brand, Modifier.weight(1f))
        }

        Info(Icons.Rounded.Place, "Zona", t.zone.name)
        Info(Icons.Rounded.LocalShipping, "Vehículo", "${t.vehicle.name} (${t.vehicle.plate})")
        // Los nombres del personal los ve solo el personal (el ayudante); el vecino nunca los recibe.
        if (kind == FollowKind.STAFF) {
            t.driver?.let { Info(Icons.Rounded.Person, "Conductor", it.name) }
            if (t.assistants.isNotEmpty()) Info(Icons.Rounded.Groups, "Ayudantes", t.assistants.joinToString(", ") { it.name })
        }
        t.distanceM?.let { Info(Icons.Rounded.Route, "Distancia", Fmt.km(it)) }

        if (kind == FollowKind.CITIZEN) RatingBox(t, onRate)
    }
}

/** Cómo calificaron el servicio los vecinos, la calificación propia y el botón para calificar (o corregirla). */
@Composable
private fun RatingBox(t: TourFollow, onRate: (Long) -> Unit) {
    val mine = t.rating.mine
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(RsuColors.Brand50).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Star, null, tint = pe.gob.rsu.conductor.ui.components.StarColor, modifier = Modifier.size(26.dp))
            Column {
                T(if (t.rating.count == 0) "Calificación: sin calificaciones" else "Calificación: ${Fmt.stars(t.rating.average)} / 5", 15, FontWeight.ExtraBold, lineHeight = 19)
                if (t.rating.count > 0) T("${t.rating.count} ${if (t.rating.count == 1) "vecino calificó" else "vecinos calificaron"} el servicio", 12, FontWeight.SemiBold, RsuColors.Muted, lineHeight = 15)
            }
        }
        if (mine != null) {
            T("Su valoración", 11, FontWeight.ExtraBold, RsuColors.Muted, letterSpacing = 1f)
            StarRow(mine.stars.toDouble(), size = 22.dp)
            mine.comment?.let { T("Comentario: $it", 14, FontWeight.Medium, lineHeight = 20) }
        }
        if (t.canRate) {
            BigButton(
                if (mine != null) "Cambiar mi valoración" else "Calificar el servicio",
                onClick = { onRate(t.id) }, style = if (mine != null) ButtonStyle.Ghost else ButtonStyle.Brand, height = 50.dp, textSize = 15,
            )
        }
    }
}

// ---- piezas -----------------------------------------------------------------------------------------------------------

/** Un dato con su icono: «Zona: Zona Norte». */
@Composable
private fun Info(icon: ImageVector, label: String, value: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
        Box(Modifier.size(34.dp).clip(RoundedCornerShape(11.dp)).background(RsuColors.Brand50), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = RsuColors.Brand, modifier = Modifier.size(18.dp))
        }
        Column(Modifier.weight(1f)) {
            T(label.uppercase(), 10, FontWeight.ExtraBold, RsuColors.Muted, lineHeight = 13, letterSpacing = 0.8f)
            T(value, 14, FontWeight.ExtraBold, lineHeight = 19)
        }
    }
}

@Composable
private fun TimeCell(label: String, value: String, dot: androidx.compose.ui.graphics.Color, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Dot(dot, 8.dp)
            T(label, 11, FontWeight.Bold, RsuColors.Muted, lineHeight = 14)
        }
        T(value, 19, FontWeight.ExtraBold, lineHeight = 24, maxLines = 1)
    }
}
