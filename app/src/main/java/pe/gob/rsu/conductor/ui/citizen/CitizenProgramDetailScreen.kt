package pe.gob.rsu.conductor.ui.citizen

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LocalShipping
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pe.gob.rsu.conductor.AppContainer
import pe.gob.rsu.conductor.RsuApp
import pe.gob.rsu.conductor.data.model.CitizenProgramming
import pe.gob.rsu.conductor.data.repo.ApiException
import pe.gob.rsu.conductor.ui.appViewModel
import pe.gob.rsu.conductor.ui.components.BigButton
import pe.gob.rsu.conductor.ui.components.ButtonStyle
import pe.gob.rsu.conductor.ui.components.EmptyState
import pe.gob.rsu.conductor.ui.components.LatLng
import pe.gob.rsu.conductor.ui.components.LocalSnackbar
import pe.gob.rsu.conductor.ui.components.MapRoundButton
import pe.gob.rsu.conductor.ui.components.MapSheetToggle
import pe.gob.rsu.conductor.ui.components.MapWithSheet
import pe.gob.rsu.conductor.ui.components.RouteMap
import pe.gob.rsu.conductor.ui.components.StatusChip
import pe.gob.rsu.conductor.ui.components.T
import pe.gob.rsu.conductor.ui.components.hasLocationPermission
import pe.gob.rsu.conductor.ui.components.rememberLocationRequester
import pe.gob.rsu.conductor.ui.components.rememberMapSheetState
import pe.gob.rsu.conductor.ui.theme.RsuColors
import pe.gob.rsu.conductor.util.Fmt
import java.time.LocalDate

/** ¿Ya se le pidió el permiso de ubicación al entrar a un detalle en esta sesión de la app? Si lo negó, no se insiste en cada pantalla. */
private var askedLocationThisSession = false

data class CitizenProgramDetailState(
    val loading: Boolean = true,
    val programming: CitizenProgramming? = null,
    val error: String? = null,
)

class CitizenProgramDetailViewModel(private val container: AppContainer, private val id: Long) : ViewModel() {
    private val _state = MutableStateFlow(CitizenProgramDetailState())
    val state: StateFlow<CitizenProgramDetailState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            try {
                _state.update { it.copy(loading = false, programming = container.citizens.programming(id), error = null) }
            } catch (e: ApiException) {
                // Si ya había datos (un refresco que falla), se conservan.
                _state.update { it.copy(loading = false, error = if (it.programming == null) e.message else null) }
            }
        }
    }
}

/** «Detalle de la programación»: qué vehículo y qué personal van, el turno y la zona; de ahí se abre el recorrido en el mapa. */
@Composable
fun CitizenProgramDetailScreen(id: Long, onBack: () -> Unit, onFollow: (Long) -> Unit) {
    val vm = appViewModel(key = "cprog_$id") { CitizenProgramDetailViewModel(it, id) }
    val s by vm.state.collectAsStateWithLifecycle()
    val p = s.programming

    // Mientras el recorrido de hoy no sale (o sigue en curso) se vuelve a consultar cada 15 s: el botón de «ver recorrido» se habilita solo.
    val watch = p != null && p.localDate == LocalDate.now() && p.tour?.isFinished != true
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(watch, lifecycleOwner) {
        if (watch) {
            lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (true) {
                    delay(15_000)
                    vm.load()
                }
            }
        }
    }

    val sheet = rememberMapSheetState()

    // «Mi ubicación»: al entrar se muestra dónde está la persona (si ya dio el permiso; si no, se le pide una sola vez por sesión). El botón
    // del mapa además centra el mapa en ella, avisa si falta el permiso o el GPS y vuelve a pedirlos.
    val context = LocalContext.current
    val container = remember { (context.applicationContext as RsuApp).container }
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()
    var me by remember { mutableStateOf<LatLng?>(null) }
    var showMe by remember { mutableStateOf(false) }
    var centerRequested by remember { mutableStateOf(false) }
    var centerWhenFound by remember { mutableStateOf(false) }
    var centerOn by remember { mutableStateOf<LatLng?>(null) }
    var centerTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(showMe) {
        if (showMe) container.locationSource.updates(5_000).collect { me = it.latitude to it.longitude }
    }
    // Al tener la primera posición, el mapa se centra en ella una vez (después la persona mueve el mapa a su gusto).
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
            if (centerRequested && !container.locationSource.enabled()) {
                scope.launch { snackbar.showSnackbar("Encienda la ubicación del teléfono para ver dónde está usted.") }
            }
            showMe = true
            if (centerRequested) centerWhenFound = true
        },
        onDenied = {
            if (centerRequested) scope.launch { snackbar.showSnackbar("Sin el permiso de ubicación no se puede mostrar dónde está usted.") }
        },
    )

    // Al entrar: con el permiso ya concedido se muestra de inmediato; sin él se pide una vez por sesión (no en cada pantalla que se abra).
    LaunchedEffect(Unit) {
        if (hasLocationPermission(context) || !askedLocationThisSession) {
            askedLocationThisSession = true
            askLocation()
        }
    }

    Column(Modifier.fillMaxSize()) {
        CitizenTopBar("Detalle de la programación", onBack)

        Box(Modifier.fillMaxSize()) {
            when {
                s.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = RsuColors.Brand) }
                p == null -> EmptyState(Icons.Rounded.CalendarMonth, "No se pudo cargar la programación", s.error ?: "Intente de nuevo.", Modifier.align(Alignment.Center))
                else -> MapWithSheet(
                    state = sheet,
                    title = "${p.zone.name} · ${Fmt.dateNumeric(p.localDate)}",
                    map = { bottomPx, ready ->
                        if (p.zone.outline.size >= 3) {
                            RouteMap(
                                Modifier.fillMaxSize(), zone = p.zone.outline, current = me, fitTrail = ready, fitCurrent = !centerRequested,
                                bottomPaddingPx = bottomPx, centerOn = centerOn, centerTick = centerTick,
                            )
                        } else {
                            Box(Modifier.fillMaxSize().background(RsuColors.Gray), contentAlignment = Alignment.Center) {
                                T("La zona todavía no tiene su mapa.", 13, FontWeight.SemiBold, RsuColors.Muted)
                            }
                        }
                    },
                    floating = {
                        if (p.zone.outline.size >= 3) {
                            Column(
                                Modifier.align(Alignment.TopEnd).padding(end = 14.dp, top = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                MapSheetToggle(sheet)
                                MapRoundButton(Icons.Rounded.MyLocation, "Mi ubicación", {
                                    centerRequested = true
                                    askLocation()
                                })
                            }
                        }
                    },
                ) {
                    Detail(p, onFollow)
                }
            }
        }
    }
}

@Composable
private fun Detail(p: CitizenProgramming, onFollow: (Long) -> Unit) {
    val (label, tone) = statusOf(p)
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        DateBadge(p.localDate)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            T("${Fmt.weekday(p.localDate)}, ${Fmt.dateNumeric(p.localDate)}", 18, FontWeight.ExtraBold, lineHeight = 23)
            StatusChip(label, tone)
        }
    }

    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(RsuColors.Surface).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Line(Icons.Rounded.Place, "Zona", p.zone.name)
        p.vehicle?.let { Line(Icons.Rounded.LocalShipping, "Vehículo", "${it.name} (${it.plate})") }
        Line(Icons.Rounded.Schedule, "Turno", Fmt.shift(p.schedule.name, p.schedule.start, p.schedule.end))
    }

    p.zone.description?.let { T(it, 13, FontWeight.Medium, RsuColors.Muted, lineHeight = 18) }

    // Solo el día de hoy y mientras el camión no termina: «avísame cuando esté a X cuadras».
    if (p.localDate == LocalDate.now() && p.tour?.isFinished != true) TruckAlertCard()

    val tour = p.tour
    when {
        tour == null -> {
            BigButton("El recorrido aún no inicia", onClick = {}, style = ButtonStyle.Off, icon = Icons.Rounded.Lock)
            T(
                "El turno es el horario en que el camión puede pasar: no se promete una hora exacta. Cuando el conductor inicie el recorrido podrá seguirlo aquí.",
                12, FontWeight.SemiBold, RsuColors.Muted, align = TextAlign.Center, modifier = Modifier.fillMaxWidth(), lineHeight = 17,
            )
        }
        tour.isLive -> BigButton("Ver dónde está el camión", onClick = { onFollow(tour.id) }, icon = Icons.Rounded.Route)
        else -> BigButton("Ver recorrido en el mapa", onClick = { onFollow(tour.id) }, icon = Icons.Rounded.Route)
    }
}

@Composable
private fun Line(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, value: String) {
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
